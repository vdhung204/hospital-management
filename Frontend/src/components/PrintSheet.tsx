import { createPortal } from 'react-dom';
import type { ReactNode } from 'react';

export default function PrintSheet({ children, close }: { children: ReactNode; close: () => void }) {
  return createPortal(
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Xem trước bản in"
      className="print-sheet fixed inset-0 z-[100] overflow-auto bg-slate-900/50 p-4"
    >
      <style>{`@media print {
        body > :not(.print-sheet) {display:none!important}
        html,body,.print-sheet {position:static!important;overflow:visible!important;height:auto!important;background:white!important;padding:0!important}
        .print-sheet tr {break-inside:avoid}
      }`}</style>
      <section className="mx-auto max-w-3xl rounded-xl bg-white p-6 text-slate-900">
        <div className="mb-5 flex justify-end gap-5 print:hidden">
          <button onClick={close}>Đóng</button>
          <button onClick={() => window.print()} className="rounded-lg bg-teal-700 px-5 py-2 text-white">
            In / Lưu PDF
          </button>
        </div>
        {children}
      </section>
    </div>,
    document.body,
  );
}
