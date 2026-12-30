import { money, time, methodNames } from './format';
import PrintSheet from '@/components/PrintSheet';
import type { InvoiceDetail, Payment } from '@/types/Billing';

export function Receipt({
  invoice,
  payment,
  close,
}: {
  invoice: InvoiceDetail;
  payment?: Payment;
  close: () => void;
}) {
  const list = payment ? [payment] : invoice.payments;
  const received = list.reduce((sum, p) => sum + p.amount, 0);
  return (
    <PrintSheet close={close}>
      <h2 className="mb-1 text-center text-xl font-bold">
        {payment ? 'Biên lai thu tiền #' + payment.id : 'Phiếu kê chi phí #' + invoice.id}
      </h2>
      <p className="mb-5 text-center text-sm">
        MediSync · Chứng từ nội bộ · {time(payment?.paidAt ?? invoice.createdAt)}
      </p>
      <p>
        {invoice.patientName} · {invoice.patientCode}
      </p>
      <p>
        Hóa đơn #{invoice.id} · Lượt khám #{invoice.encounterId}
      </p>
      {!payment && (
        <>
          <table className="my-4 w-full text-left text-sm">
            <thead>
              <tr>
                <th>Dịch vụ</th>
                <th>SL</th>
                <th>Đơn giá</th>
                <th>Thành tiền</th>
                <th>BHYT</th>
              </tr>
            </thead>
            <tbody>
              {invoice.lines.map((l) => (
                <tr key={l.id} className="border-b">
                  <td className="py-2">{l.serviceItemName}</td>
                  <td>{l.quantity}</td>
                  <td>{money(l.unitPrice)}</td>
                  <td>{money(l.lineAmount)}</td>
                  <td>{money(l.insuranceAmount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p>
            Tổng chi phí {money(invoice.totalAmount)} · BHYT {money(invoice.totalInsuranceAmount)} · Giảm{' '}
            {money(invoice.discount)}
          </p>
          <p>Người bệnh phải trả {money(invoice.netAmount)}</p>
        </>
      )}
      {list.map((p) => (
        <p key={p.id} className="my-2 break-words text-sm">
          {time(p.paidAt)} · {methodNames[p.method] ?? p.method} · {p.refNumber} · {money(p.amount)}
        </p>
      ))}
      <p className="mt-3 border-t py-3 font-bold">
        {payment ? 'Số tiền thu lần này' : 'Đã thu'} {money(received)}
      </p>
      {!payment && <p>Còn phải thu {money(invoice.netAmount - received)}</p>}
      <p className="mt-8 flex justify-around pb-16">
        <span>Người nộp tiền</span>
        <span>Người thu tiền</span>
      </p>
    </PrintSheet>
  );
}
