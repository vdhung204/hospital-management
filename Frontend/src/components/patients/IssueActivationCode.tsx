import { useRef, useState } from 'react';
import { isAxiosError } from 'axios';
import { toast } from 'react-toastify';
import { patientService, type IssuedCode } from '@/services/patientService';
import type { Patient } from '@/types/Patient';

export default function IssueActivationCode({ patient }: { patient: Patient }) {
    const dialog = useRef<HTMLDialogElement>(null);
    const busy = useRef(false);
    const [sending, setSending] = useState(false);
    const [issued, setIssued] = useState<IssuedCode | null>(null);

    async function issue() {
        if (busy.current || issued) return;
        if (!window.confirm('Cấp mã cho ' + patient.fullName + ' (' + patient.patientCode +
            ')? Mã cũ sẽ bị thu hồi. Chỉ tiếp tục sau khi xác minh danh tính.')) return;
        busy.current = true;
        setSending(true);
        try {
            const data = await patientService.issueActivationCode(patient.id);
            setIssued(data);
            dialog.current?.showModal();
        } catch (error) {
            toast.error(isAxiosError(error) && error.response?.status === 409
                ? 'Không xác định được một tài khoản chờ kích hoạt cho hồ sơ này.'
                : 'Chưa xác nhận được kết quả cấp mã. Hãy kiểm tra trước khi cấp lại.');
        } finally {
            busy.current = false;
            setSending(false);
        }
    }

    return (
        <>
            <button type="button" disabled={sending || !!issued} onClick={issue}
                className="rounded-lg px-2 text-sm text-teal-700 hover:bg-teal-50 disabled:opacity-50">
                {sending ? 'Đang cấp…' : 'Cấp mã'}
            </button>
            <dialog ref={dialog} onClose={() => setIssued(null)}
                className="m-auto max-w-sm rounded-2xl p-6 text-left shadow-lg backdrop:bg-black/40">
                {issued && <>
                    <h2 className="font-bold">Mã kích hoạt cho {patient.patientCode}</h2>
                    <p>Tên đăng nhập <strong>{issued.username}</strong></p>
                    <p className="my-4 font-mono text-3xl tracking-widest">{issued.activationCode}</p>
                    <p>Hết hạn lúc {issued.expiresAt.replace('T', ' ').slice(0, 19)} theo giờ máy chủ.</p>
                    <button type="button" className="mt-4 rounded-lg bg-teal-700 px-4 py-2 text-white"
                        onClick={() => dialog.current?.close()}>Đã bàn giao, đóng mã</button>
                </>}
            </dialog>
        </>
    );
}
