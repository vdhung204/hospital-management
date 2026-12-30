import { useMemo, useEffect, useState } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { ChevronLeft, Printer, CheckCircle, Save } from 'lucide-react';
import { toast } from 'react-toastify';

// Import Services & Types
import { encounterService } from '../../services/encounterService';
import { medicalService } from '../../services/medicalService';
import type { EncounterDetail } from '@/types/Encounter';
import type { Drug, UI_PrescriptionItem } from '@/types/MedicalExam';
import type { ClinicalNote } from '@/types/Encounter';

// Import các Component Con vừa tạo
import DiagnosisTab from '@/components/medicalExam/DiagnosisTab';
import PrescriptionTab from '@/components/medicalExam/PrescriptionTab';
import LabTab from '@/components/medicalExam/LabTab';
import VitalSignsCard from '@/components/medicalExam/VitalSignsCard';

const MedicalExamPage = () => {
  const { id } = useParams();
  // Đổi id sẽ tạo form mới, tránh mang bản nháp sang bệnh nhân khác.
  return <ExamForm key={id} encounterId={Number(id)} />;
};

const ExamForm = ({ encounterId }: { encounterId: number }) => {
  const navigate = useNavigate();
  // --- STATE QUẢN LÝ ---
  const [activeTab, setActiveTab] = useState<'diagnosis' | 'prescription' | 'lab'>('diagnosis');
  const [encounter, setEncounter] = useState<EncounterDetail | null>(null);

  // Dữ liệu dùng chung cho các Tab
  const [allDrugs, setAllDrugs] = useState<Drug[]>([]);

  // State của từng Tab (Lifted State Up)
  const [historyNotes, setHistoryNotes] = useState<ClinicalNote[]>([]);
  const [diagnosis, setDiagnosis] = useState('');
  const [icd10, setIcd10] = useState('');
  const [isPrimary, setIsPrimary] = useState(false);
  const [noteContent, setNoteContent] = useState(''); // Nội dung đã được format
  const [currentNoteType, setCurrentNoteType] = useState('SOAP'); // Mặc định SOAP
  const [prescriptionItems, setPrescriptionItems] = useState<UI_PrescriptionItem[]>([]);
  const [prescriptionStatus, setPrescriptionStatus] = useState('');
  const [loadError, setLoadError] = useState('');
  const [isSaving, setIsSaving] = useState(false);
  const [itemsChanged, setItemsChanged] = useState(false);
  const [revision, setRevision] = useState(0);

  // Chỉ chạy khi mở lượt khám hoặc bấm thử lại.
  useEffect(() => {
    let cancelled = false;
    const load = async () => {
      setLoadError('');
      if (!Number.isSafeInteger(encounterId) || encounterId <= 0) {
        setLoadError('Mã lượt khám không hợp lệ.');
        return;
      }
      try {
        const detail = await encounterService.getDetail(encounterId);
        if (cancelled) return;

        const editable = ['WAITING', 'IN_PROGRESS'].includes(detail.status);
        const drugs = editable ? await medicalService.getAllDrugs() : [];
        if (cancelled) return;

        // updateStatus trả về void. Chỉ đổi trạng thái trên màn hình khi PUT thành công.
        if (detail.status === 'WAITING') {
          await encounterService.updateStatus(encounterId, 'IN_PROGRESS');
          if (cancelled) return;
        }
        const saved = detail.prescriptions?.[0];
        setPrescriptionStatus(saved?.status ?? '');
        setPrescriptionItems((saved?.items ?? []).map(item => ({
          tempId: item.id, drugId: item.drugId, drugName: item.drugName,
          unit: item.form || 'Đv', strength: item.strength, quantity: item.quantity,
          dose: item.dose, usage: item.dose, frequency: item.frequency,
          durationDays: item.durationDays,
        })));
        setHistoryNotes(detail.notes ?? []);
        setAllDrugs(drugs);
        setEncounter(detail.status === 'WAITING' ? { ...detail, status: 'IN_PROGRESS' } : detail);
      } catch {
        if (!cancelled) setLoadError('Không thể tải hoặc bắt đầu lượt khám. Hãy kiểm tra lại hàng đợi.');
      }
    };
    void load();
    return () => { cancelled = true; };
  }, [encounterId, revision]);

  // Giữ cùng object khi nhập ghi chú để VitalSignsCard không reset form.
  const vitals = useMemo(() => ({
    height: encounter?.height, weight: encounter?.weight,
    temperature: encounter?.temperature, pulse: encounter?.pulse,
    bloodPressure: encounter?.bloodPressure,
  }), [encounter]);

  const refreshVitals = async () => {
    try {
      const fresh = await encounterService.getDetail(encounterId);
      // Các tab dùng state riêng nên bản nháp vẫn được giữ.
      setEncounter(fresh);
    } catch {
      toast.warning('Đã lưu sinh hiệu nhưng chưa tải lại được thông tin.');
    }
  };

  const canEdit = encounter?.status === 'IN_PROGRESS' && !isSaving;

  // true báo cho DiagnosisTab biết có thể đóng cửa sổ nhập liệu.
  const handleSave = async (isDraft: boolean): Promise<boolean> => {
    if (!canEdit) return false;
    if (!isDraft && !window.confirm('Xác nhận hoàn thành lượt khám?')) return false;

    setIsSaving(true);
    let step = 'ghi chú';
    try {
      const content = [noteContent.trim(), diagnosis.trim() && '[CHẨN ĐOÁN SƠ BỘ]: ' + diagnosis.trim()]
        .filter(Boolean).join('\n\n');
      if (content) {
        const note = await encounterService.addNote(encounterId, {
          noteType: currentNoteType, content,
        });
        setHistoryNotes(previous => [...previous, note]);
        setNoteContent('');
        setDiagnosis('');
      }

      step = 'chẩn đoán';
      if (icd10.trim()) {
        await encounterService.saveDiagnoses(encounterId, {
          icd10Code: icd10.trim(), primary: isPrimary,
        });
        setIcd10('');
        setIsPrimary(false);
      }

      step = 'đơn thuốc';
      if (itemsChanged && prescriptionStatus !== 'DONE') {
        const items = prescriptionItems.map(item => ({
          drugId: item.drugId, quantity: item.quantity, dose: item.dose,
          frequency: item.frequency || 'Hàng ngày', durationDays: item.durationDays,
        }));
        if (items.length || prescriptionStatus) {
          const saved = await medicalService.createPrescription(encounterId, { items });
          setPrescriptionStatus(saved.status);
        }
        setItemsChanged(false);
      }

      if (isDraft) {
        toast.success(prescriptionItems.length
          ? 'Đã lưu. Đơn thuốc sẽ hiện bên dược sĩ sau khi hoàn thành lượt khám.'
          : 'Đã lưu dữ liệu.');
      } else {
        step = 'trạng thái hoàn thành';
        await encounterService.updateStatus(encounterId, 'COMPLETED');
        toast.success('Đã hoàn thành lượt khám.');
        navigate('/doctor/queue', { replace: true });
      }
      return true;
    } catch {
      toast.error('Không lưu được ' + step + '. Hãy kiểm tra các phần đã lưu trước khi thử lại.');
      return false;
    } finally {
      setIsSaving(false);
    }
  };

  const handlePrint = () => {
    toast.warn("Chức năng đang được phát triển!");
  }
  if (loadError) return (
    <div className="p-10 text-center" role="alert">
      <p>{loadError}</p>
      <button className="p-3 text-teal-700" onClick={() => setRevision(n => n + 1)}>Thử lại</button>
      <button className="p-3" onClick={() => navigate('/doctor/queue')}>Về hàng đợi</button>
    </div>
  );
  if (!encounter) return <div className="p-10 text-center">Đang tải...</div>;
  const { patient } = encounter;

  return (
    <div className="h-[calc(100vh-80px)] flex flex-col space-y-4 bg-gray-50 p-4">
      {/* HEADER: Giữ nguyên như cũ, chỉ rút gọn code cho dễ nhìn */}
      <div className="flex items-center justify-between bg-white p-4 rounded-xl shadow-sm border border-gray-200">
        <div className="flex items-center gap-4">
          <button onClick={() => navigate('/doctor/queue')} className="p-2 hover:bg-gray-100 rounded-lg text-gray-500"><ChevronLeft size={24} /></button>
          <div>
            <h1 className="text-xl font-bold text-gray-800">Khám bệnh {encounter.status !== 'IN_PROGRESS' && '(Chỉ xem)'}</h1>
            <div className="text-sm text-gray-500">Mã hồ sơ: <span className="font-mono font-bold text-teal-600">#{encounterId}</span></div>
          </div>
        </div>
        <div className="flex gap-3">
          <button className="flex items-center gap-2 px-4 py-2 border border-gray-300 rounded-lg text-gray-600 hover:bg-gray-50 text-sm font-medium"
            onClick={() => handlePrint()}
          >
            <Printer size={18} /> In phiếu</button>
          <button disabled={!canEdit} onClick={() => handleSave(true)}
            className="flex items-center gap-2 px-4 py-2 border border-teal-600 rounded-lg text-teal-700 disabled:opacity-50">
            <Save size={18} /> {isSaving ? 'Đang lưu…' : 'Lưu lại'}
          </button>
          <button disabled={!canEdit} onClick={() => handleSave(false)}
            className="flex items-center gap-2 px-5 py-2 bg-teal-600 text-white rounded-lg disabled:opacity-50">
            <CheckCircle size={18} /> Hoàn thành
          </button>
        </div>
      </div>

      <div className="flex-1 grid grid-cols-12 gap-6 overflow-hidden">
        {/* CỘT TRÁI: THÔNG TIN (Giữ nguyên) */}
        <div className="col-span-12 lg:col-span-3 flex flex-col gap-4 overflow-y-auto pr-1">
          <div className="bg-white rounded-xl shadow-sm border border-gray-200 p-5">
            <div className="text-center mb-4">
              <div className="w-16 h-16 bg-teal-50 rounded-full flex items-center justify-center text-teal-700 text-xl font-bold mx-auto mb-2">{patient.fullName.charAt(0)}</div>
              <h3 className="font-bold text-gray-800">{patient.fullName}</h3>
              <p className="text-sm text-gray-500">{patient.patientCode}</p>
            </div>
            <div className="space-y-3 text-sm border-t pt-3">
              <div className="flex justify-between"><span className="text-gray-500">Giới tính</span> <span className="font-medium">{patient.gender}</span></div>
              <div className="flex justify-between"><span className="text-gray-500">Ngày sinh</span> <span className="font-medium">{patient.dateOfBirth}</span></div>
              <div className="flex justify-between"><span className="text-gray-500">Địa chỉ</span> <span className="font-medium truncate max-w-[150px]">{patient.address}</span></div>
            </div>
          </div>
          <fieldset disabled={!canEdit}>
            <VitalSignsCard encounterId={encounterId} initialData={vitals} onUpdate={refreshVitals} />
          </fieldset>
        </div>

        {/* CỘT PHẢI: GỌI CÁC TAB COMPONENT */}
        <div className="col-span-12 lg:col-span-9 flex flex-col h-full bg-white rounded-xl shadow-sm border border-gray-200 overflow-hidden">
          <div className="flex border-b border-gray-100">
            {/* Navigation giữ nguyên, chỉ đổi activeTab */}
            <button onClick={() => setActiveTab('diagnosis')} className={`flex-1 py-4 text-sm font-medium border-b-2 ${activeTab === 'diagnosis' ? 'border-teal-600 text-teal-700 bg-teal-50/50' : 'border-transparent text-gray-500'}`}>Khám & Chẩn đoán</button>
            <button onClick={() => setActiveTab('lab')} className={`flex-1 py-4 text-sm font-medium border-b-2 ${activeTab === 'lab' ? 'border-teal-600 text-teal-700 bg-teal-50/50' : 'border-transparent text-gray-500'}`}>Chỉ định CLS</button>
            <button onClick={() => setActiveTab('prescription')} className={`flex-1 py-4 text-sm font-medium border-b-2 ${activeTab === 'prescription' ? 'border-teal-600 text-teal-700 bg-teal-50/50' : 'border-transparent text-gray-500'}`}>Kê đơn thuốc</button>
          </div>

          <fieldset disabled={!canEdit} className="min-w-0 min-h-0 flex-1 p-6 overflow-y-auto">
            {/* Render Conditional */}
            {activeTab === 'diagnosis' && (
              <DiagnosisTab
                historyNotes={historyNotes}
                setNoteContent={setNoteContent}
                setNoteTypeParent={setCurrentNoteType}
                diagnosis={diagnosis} setDiagnosis={setDiagnosis}
                icd10={icd10} setIcd10={setIcd10}
                isPrimary={isPrimary} setIsPrimary={setIsPrimary}
                onSave={() => handleSave(true)}
              />
            )}

            {activeTab === 'lab' && <LabTab />}

            {activeTab === 'prescription' && (
              <PrescriptionTab
                allDrugs={allDrugs}
                items={prescriptionItems}
                setItems={update => {
                  setPrescriptionItems(update);
                  setItemsChanged(true);
                }}
                prescriptionStatus={prescriptionStatus}
              />
            )}


          </fieldset>
        </div>
      </div>
    </div>
  );
};

export default MedicalExamPage;
