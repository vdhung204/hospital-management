import { getErrorMessage } from '@/utils/errorHandler';
import { readUser } from '@/utils/session';
import { useEffect, useRef, useState } from 'react';
import { isAxiosError } from 'axios';
import { Pill, CheckCircle, User, Box, AlertCircle, History } from 'lucide-react';
import { toast } from 'react-toastify';
import { pharmacyService, type AllocationResult } from '@/services/pharmacyService';
import type { PrescriptionResponse, PrescriptionItemResponse } from '@/types/MedicalExam';
import DispenseHistoryModal from '@/components/pharmacy/DispenseHistoryModal';

type Action = 'queue' | 'allocate' | 'dispense' | null;
type Plan = Record<number, AllocationResult>;

// Gom các dòng trùng thuốc trước khi xin gợi ý lô. Không thay đổi đơn gốc.
function groupDrugs(items: PrescriptionItemResponse[]) {
  const groups = new Map<number, PrescriptionItemResponse>();
  for (const line of items) {
    const current = groups.get(line.drugId);
    if (current) current.quantity += line.quantity;
    else groups.set(line.drugId, { ...line });
  }
  return Array.from(groups.values());
}

function hasFullAllocation(lines: PrescriptionItemResponse[], plan: Plan) {
  const seen = new Set<number>();
  return lines.length > 0 && lines.every(line => {
    const result = plan[line.drugId];
    if (!result?.enoughStock || result.drugId !== line.drugId ||
        result.totalAllocated !== line.quantity || !result.items.length) return false;
    let total = 0;
    for (const batch of result.items) {
      if (seen.has(batch.batchId) || !Number.isSafeInteger(batch.allocatedQuantity)
          || batch.allocatedQuantity <= 0) return false;
      seen.add(batch.batchId);
      total += batch.allocatedQuantity;
    }
    return total === line.quantity;
  });
}

function reportError(error: unknown, submitting = false) {
  const status = isAxiosError(error) ? error.response?.status : undefined;
  const messages: Record<number, string> = {
    400: 'Dữ liệu không hợp lệ. Kiểm tra lại đơn và số lượng.',
    401: 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.',
    403: 'Tài khoản không có quyền thực hiện thao tác này.',
    404: 'Không tìm thấy dữ liệu cần thiết. Hãy tải lại danh sách.',
    409: 'Đơn hoặc tồn kho không còn phù hợp. Kiểm tra lại trước khi chọn lô.',
  };
  const fallback = submitting
    ? 'Chưa xác định được kết quả xuất kho. Hãy kiểm tra lịch sử trước khi thử lại.'
    : 'Không tải được dữ liệu. Hãy thử lại.';
  const message = getErrorMessage(error, status ? messages[status] ?? fallback : fallback);
  // Các phiên bản API trước chỉ trả về thông báo chung cho hồ sơ nhân viên.
  toast.error(submitting && status === 404 && message === 'Không tìm thấy nhân viên!'
    ? 'Tài khoản chưa liên kết với hồ sơ dược sĩ. Vui lòng liên hệ quản trị viên.'
    : message);
}

const PharmacyPage = () => {
  const [pendingList, setPendingList] = useState<PrescriptionResponse[]>([]);
  const [selectedPrescription, setSelectedPrescription] = useState<PrescriptionResponse | null>(null);
  const [allocations, setAllocations] = useState<Plan>({});
  const [showHistoryModal, setShowHistoryModal] = useState(false);
  const [action, setAction] = useState<Action>('queue');
  const busy = useRef(false);
  const queueVersion = useRef({ value: 0 });

  // Đây là quyền hiển thị. Backend vẫn kiểm tra quyền thực sự.
  const roles = readUser()?.roles ?? [];
  const isPharmacist = roles.includes('PHARMACIST');
  const lines = groupDrugs(selectedPrescription?.items ?? []);
  const canAllocate = isPharmacist && selectedPrescription?.status === 'ACTIVE' && selectedPrescription.paymentCleared === true
    && lines.length > 0 && action === null;
  const canDispense = canAllocate && hasFullAllocation(lines, allocations);

  // Mỗi lần tải lại đều bỏ lựa chọn cũ để không dùng nhầm lô.
  async function loadQueue() {
    const version = ++queueVersion.current.value;
    setAction('queue');
    setSelectedPrescription(null);
    setAllocations({});
    try {
      const data = await pharmacyService.getPendingPrescriptions();
      if (version === queueVersion.current.value) setPendingList(data);
    } catch (error) {
      if (version === queueVersion.current.value) {
        setPendingList([]);
        reportError(error);
      }
    } finally {
      if (version === queueVersion.current.value) setAction(null);
    }
  }

  useEffect(() => {
    const version = queueVersion.current;
    void loadQueue();
    return () => { version.value++; };
  }, []);

  async function handleAutoAllocate() {
    if (!canAllocate || busy.current) return;
    busy.current = true;
    setAction('allocate');
    setAllocations({});
    try {
      const plan: Plan = {};
      for (const line of lines) {
        plan[line.drugId] = await pharmacyService.allocateBatch(line.drugId, line.quantity);
      }
      setAllocations(plan);
      if (!hasFullAllocation(lines, plan)) toast.warning('Chưa phân bổ đủ thuốc cho cả đơn.');
    } catch (error) {
      reportError(error);
      if (isAxiosError(error) && [404, 409].includes(error.response?.status ?? 0)) {
        await loadQueue();
      }
    } finally {
      busy.current = false;
      setAction(null);
    }
  }

  async function handleDispense() {
    if (!selectedPrescription || !canDispense || busy.current) return;
    if (!window.confirm('Xác nhận cấp đơn #' + selectedPrescription.id + ' và trừ tồn kho?')) return;

    busy.current = true;
    setAction('dispense');
    try {
      const items = lines.flatMap(line => allocations[line.drugId].items.map(batch => ({
        drugBatchId: batch.batchId,
        quantity: batch.allocatedQuantity,
      })));
      await pharmacyService.createDispense({ prescriptionId: selectedPrescription.id, items });
      toast.success('Đã xuất thuốc cho đơn #' + selectedPrescription.id);
    } catch (error) {
      reportError(error, true);
    } finally {
      // Không tự gửi lại POST khi lỗi mạng. Luôn bỏ gợi ý cũ và tải lại hàng đợi.
      await loadQueue();
      busy.current = false;
    }
  }

  return (
    <div className="flex h-[calc(100vh-64px)] bg-gray-50 p-4 gap-4">

      {/* --- CỘT TRÁI: DANH SÁCH CHỜ --- */}
      <div className="w-1/3 bg-white rounded-xl border border-gray-200 flex flex-col overflow-hidden">
         <div className="p-4 border-b bg-teal-50">
            <h3 className="font-bold text-teal-800 flex items-center gap-2"><Pill size={20}/> Chờ cấp phát ({pendingList.length})</h3>
            <p className="mt-1 text-xs text-slate-600">Chỉ hiển thị đơn đang hiệu lực khi bác sĩ đã hoàn thành lượt khám.</p>
            <button disabled={action !== null} onClick={() => void loadQueue()}
                className="text-sm text-teal-800 disabled:opacity-50">
                {action === 'queue' ? 'Đang tải…' : 'Tải lại danh sách'}
            </button>
            <button
                onClick={() => setShowHistoryModal(true)}
                className="text-teal-600 hover:bg-teal-100 p-2 rounded-lg transition-colors"
                title="Xem lịch sử xuất kho"
            >
                <History size={20} />
            </button>
         </div>
         <div className="flex-1 overflow-y-auto p-2 space-y-2">
            {pendingList.map(p => (
                <div
                    key={p.id}
                    aria-disabled={action !== null}
                    onClick={() => {
                      if (busy.current || action !== null) return;
                      setSelectedPrescription(p);
                      setAllocations({});
                    }}
                    className={`p-4 rounded-lg border cursor-pointer transition-all ${selectedPrescription?.id === p.id ? 'bg-teal-50 border-teal-500 ring-1 ring-teal-500' : 'bg-white border-gray-100 hover:border-teal-200'}`}
                >
                    <div className="flex justify-between items-start mb-2">
                        <span className="font-bold text-gray-700">Đơn #{p.id}</span>
                        <span className="text-xs text-gray-500">{new Date(p.createdAt).toLocaleDateString('vi-VN')}</span>
                    </div>
                    <div className="text-sm text-gray-600 flex items-center gap-2 mb-1">
                        <User size={14}/> BS. {p.prescriberName || 'Unknown'}
                    </div>
                    <div className="text-xs bg-gray-100 inline-block px-2 py-1 rounded text-gray-500">
                        {groupDrugs(p.items).length} loại thuốc · {p.paymentCleared ? 'Đã thu đủ' : 'Chờ thanh toán / đối soát'}
                    </div>
                </div>
            ))}
         </div>
      </div>

      {/* --- CỘT PHẢI: CHI TIẾT CẤP PHÁT --- */}
      <div className="flex-1 bg-white rounded-xl border border-gray-200 flex flex-col overflow-hidden">
         {selectedPrescription ? (
             <>
                <div className="p-5 border-b flex justify-between items-center">
                    <div>
                        <h2 className="text-xl font-bold text-gray-800">Chi tiết cấp phát</h2>
                        <p className="text-sm text-gray-500">Mã đơn: #{selectedPrescription.id} · Lượt khám #{selectedPrescription.encounterId}</p>
                        {!selectedPrescription.paymentCleared && <p className="text-amber-800 text-sm">Chưa xác nhận đủ viện phí. Tải lại sau khi thu ngân đối soát.</p>}
                    </div>
                    <button
                        disabled={!canAllocate}
                        onClick={handleAutoAllocate}
                        className="disabled:opacity-50 bg-blue-50 text-blue-600 border border-blue-200 px-4 py-2 rounded-lg font-bold text-sm hover:bg-blue-100 flex items-center gap-2"
                    >
                        <Box size={18}/> {!isPharmacist ? 'Chỉ xem' : action === 'allocate' ? 'Đang chọn lô…' : 'Chọn lô theo hạn dùng (FEFO)'}
                    </button>
                </div>

                <div className="flex-1 overflow-y-auto p-5">
                    <table className="w-full text-sm text-left">
                        <thead className="bg-gray-50 text-gray-600 font-bold uppercase text-xs">
                            <tr>
                                <th className="px-4 py-3">Tên thuốc</th>
                                <th className="px-4 py-3 text-center">Yêu cầu</th>
                                <th className="px-4 py-3">Lô dự kiến và hạn dùng</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-gray-100">
                            {lines.map(item => {
                                const alloc = allocations[item.drugId];
                                return (
                                    <tr key={item.id} className="hover:bg-gray-50">
                                        <td className="px-4 py-3 font-medium">
                                            {item.drugName} <span className="text-gray-400 font-normal">({item.strength})</span>
                                        </td>
                                        <td className="px-4 py-3 text-center">
                                            <span className="font-bold text-lg">{item.quantity}</span> {item.form}
                                        </td>
                                        <td className="px-4 py-3">
                                            {!alloc ? (
                                                <span className="text-gray-400 italic text-xs">Chưa chọn lô</span>
                                            ) : (
                                                <div className="space-y-1">
                                                    {!alloc.enoughStock && (
                                                        <div className="text-red-500 text-xs font-bold flex items-center gap-1"><AlertCircle size={12}/> Không đủ tồn kho</div>
                                                    )}
                                                    {alloc.items.map(batch => (
                                                        <div key={batch.batchId} className="flex justify-between gap-2 bg-green-50 p-2 text-xs">
                                                            <span>Lô {batch.batchNumber}</span>
                                                            <span>HSD {batch.expiryDate}</span>
                                                            <strong>SL {batch.allocatedQuantity}</strong>
                                                        </div>
                                                    ))}
                                                </div>
                                            )}
                                        </td>
                                    </tr>
                                )
                            })}
                        </tbody>
                    </table>
                </div>

                <div className="p-5 border-t bg-gray-50 flex justify-end">
                    <button
                        onClick={handleDispense}
                        disabled={!canDispense}
                        className={`px-6 py-3 rounded-xl font-bold text-white shadow-lg flex items-center gap-2 ${
                            !canDispense ? 'bg-gray-400 cursor-not-allowed' : 'bg-teal-600 hover:bg-teal-700'
                        }`}
                    >
                       <CheckCircle size={20}/> {action === 'dispense' ? 'Đang xuất…' : 'Xác nhận xuất thuốc'}
                    </button>
                </div>
             </>
         ) : (
             <div className="flex-1 flex flex-col items-center justify-center text-gray-400">
                 <Pill size={64} className="opacity-20 mb-4"/>
                 <p>Chọn đơn thuốc bên trái để cấp phát</p>
             </div>
         )}
      </div>
      {/* --- HIỂN THỊ MODAL LỊCH SỬ --- */}
      <DispenseHistoryModal
        isOpen={showHistoryModal}
        onClose={() => setShowHistoryModal(false)}
      />
    </div>
  );
};

export default PharmacyPage;
