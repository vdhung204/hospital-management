import { useEffect, useRef, useState } from 'react';
import { FileText, Printer, QrCode, Search } from 'lucide-react';
import { toast } from 'react-toastify';
import { billingService as api } from '@/services/billingService';
import { getErrorMessage, handleError } from '@/utils/errorHandler';
import { hospitalToday } from '@/utils/hospitalDate';
import type { BillingFilter, BillingVisit, InvoiceDetail, Payment, VisitStatus } from '@/types/Billing';
import { Receipt } from './receipt';
import { money, time, methodNames } from './format';

const labels: Record<VisitStatus, string> = {
  NOT_INVOICED: 'Chưa lập hóa đơn',
  DRAFT: 'Chưa thu',
  PARTIAL: 'Đã thu một phần',
  PAID: 'Đã thanh toán đủ',
  CANCELLED: 'Đã hủy',
  INCOMPLETE: 'Còn khoản chưa lập',
  REVIEW: 'Cần đối soát',
};
const field = 'min-w-0 rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm';
const primary =
  'rounded-lg bg-teal-700 px-4 py-2 text-sm font-semibold text-white hover:bg-teal-800 disabled:opacity-50';
const secondary =
  'rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm font-medium hover:bg-slate-50 disabled:opacity-50';
const qrPattern = /^HM-V1-([1-9]\d{0,14})$/;

async function decode(file: File) {
  const image = await createImageBitmap(file);
  try {
    const scale = Math.min(1, 1800 / Math.max(image.width, image.height));
    const canvas = document.createElement('canvas');
    canvas.width = image.width * scale;
    canvas.height = image.height * scale;
    const ctx = canvas.getContext('2d');
    if (!ctx) throw Error();
    ctx.drawImage(image, 0, 0, canvas.width, canvas.height);
    const { data, width, height } = ctx.getImageData(0, 0, canvas.width, canvas.height);
    const jsQR = (await import('jsqr')).default;
    const value = jsQR(data, width, height)?.data ?? '';
    if (!qrPattern.test(value)) throw Error();
    return value;
  } finally {
    image.close();
  }
}

function Badge({ state }: { state: VisitStatus }) {
  const colors =
    state === 'PAID'
      ? 'bg-teal-50 text-teal-800'
      : state === 'REVIEW'
        ? 'bg-red-50 text-red-700'
        : 'bg-amber-50 text-amber-900';
  return <span className={'rounded-md px-2 py-1 text-xs font-semibold ' + colors}>{labels[state]}</span>;
}

export default function CashierPage() {
  const [keyword, setKeyword] = useState('');
  const [date, setDate] = useState(hospitalToday);
  const [status, setStatus] = useState('');
  const [query, setQuery] = useState<BillingFilter>({ date, page: 0 });
  const [rows, setRows] = useState<BillingVisit[]>([]);
  const [more, setMore] = useState(false);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<number>();
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  const fileInput = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const request = new AbortController();
    setLoading(true);
    setError('');
    api
      .search(query, request.signal)
      .then((result) => {
        if (!request.signal.aborted) {
          setRows(result.items);
          setMore(result.hasNext);
        }
      })
      .catch((e) => {
        if (!request.signal.aborted) setError(getErrorMessage(e, 'Không tải được lượt khám.'));
      })
      .finally(() => {
        if (!request.signal.aborted) setLoading(false);
      });
    return () => request.abort();
  }, [query, revision]);

  function find(text: string) {
    const code = qrPattern.exec(text.trim());
    setSelected(undefined);
    if (code) {
      setDate('');
      setStatus('');
      setQuery({ encounterId: Number(code[1]), page: 0 });
    } else {
      setQuery({ keyword: text.trim(), date: date || undefined, paymentStatus: status, page: 0 });
    }
  }

  return (
    <main className="mx-auto max-w-screen-2xl space-y-4 p-3 text-slate-800 md:p-6">
      <h1 className="text-2xl font-bold">Thanh toán viện phí</h1>
      <form
        className="flex flex-wrap items-end gap-3 rounded-xl border bg-white p-4"
        onSubmit={(e) => {
          e.preventDefault();
          if (!busy) find(keyword);
        }}
      >
        <label className="flex min-w-[190px] flex-1 flex-col gap-1 text-sm">
          Tìm bệnh nhân
          <input
            className={field}
            maxLength={100}
            placeholder="Tên, mã bệnh nhân, số điện thoại hoặc mã QR"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
          />
        </label>
        <label className="flex flex-col gap-1 text-sm">
          Ngày khám
          <input type="date" className={field} value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
        <label className="flex flex-col gap-1 text-sm">
          Thanh toán
          <select className={field} value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">Tất cả</option>
            <option value="UNPAID">Chưa thu đủ</option>
            {Object.entries(labels).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </label>
        <button disabled={busy} className={primary + ' flex items-center gap-2'}>
          <Search size={17} />
          Tìm kiếm
        </button>
        <button
          type="button"
          className={secondary + ' flex items-center gap-2'}
          disabled={busy}
          onClick={() => fileInput.current?.click()}
        >
          <QrCode size={17} />
          Quét ảnh QR
        </button>
        <input
          hidden
          type="file"
          accept="image/*"
          ref={fileInput}
          onChange={async (e) => {
            const file = e.target.files?.[0];
            e.target.value = '';
            if (!file) return;
            setBusy(true);
            try {
              const code = await decode(file);
              setKeyword(code);
              find(code);
            } catch {
              toast.error(
                'Không đọc được mã QR phiếu khám. Chọn ảnh rõ hơn hoặc tìm bằng thông tin bệnh nhân.',
              );
            } finally {
              setBusy(false);
            }
          }}
        />
      </form>
      <div className="grid items-start gap-4 xl:grid-cols-[minmax(320px,2fr)_minmax(0,3fr)]">
        <section className="overflow-hidden rounded-xl border bg-white">
          <h2 className="border-b bg-slate-50 p-4 font-semibold">Lượt khám đã hoàn thành</h2>
          {loading ? (
            <p className="p-5" role="status">
              Đang tìm…
            </p>
          ) : error ? (
            <p className="p-5 text-red-700" role="alert">
              {error}
            </p>
          ) : !rows.length ? (
            <p className="p-5">
              Không có lượt phù hợp. Kiểm tra ngày khám, bộ lọc và trạng thái hoàn thành.
            </p>
          ) : (
            rows.map((v) => (
              <button
                key={v.encounterId}
                disabled={busy}
                aria-pressed={selected === v.encounterId}
                className={
                  'block w-full space-y-1 border-b border-l-4 p-4 text-left text-sm hover:bg-teal-50 ' +
                  (selected === v.encounterId ? 'border-l-teal-600 bg-teal-50' : 'border-l-transparent')
                }
                onClick={() => setSelected(v.encounterId)}
              >
                <span className="flex flex-wrap items-center justify-between gap-2">
                  <strong>
                    {v.patientName} · {v.patientCode}
                  </strong>
                  <Badge state={v.paymentStatus} />
                </span>
                <span className="block text-slate-600">
                  {v.dateOfBirth ? time(v.dateOfBirth).trim() : 'Chưa có ngày sinh'} ·{' '}
                  {v.phone || 'Chưa có SĐT'}
                </span>
                <span className="block">
                  {time(v.visitDate)} · #{v.encounterId}
                </span>
                <span className="block text-slate-600">
                  {v.departmentName} {v.doctorName && '· ' + v.doctorName}
                </span>
              </button>
            ))
          )}
          <div className="flex items-center justify-between p-3 text-sm">
            <button
              className={secondary}
              disabled={busy || loading || !query.page}
              onClick={() => {
                setSelected(undefined);
                setQuery({ ...query, page: query.page - 1 });
              }}
            >
              Trước
            </button>
            Trang {query.page + 1}
            <button
              className={secondary}
              disabled={busy || loading || !more || !!error}
              onClick={() => {
                setSelected(undefined);
                setQuery({ ...query, page: query.page + 1 });
              }}
            >
              Sau
            </button>
          </div>
        </section>
        {selected ? (
          <VisitPanel
            key={selected}
            id={selected}
            busy={busy}
            setBusy={setBusy}
            refresh={() => setRevision((n) => n + 1)}
          />
        ) : (
          <div className="rounded-xl border border-dashed bg-white p-10 text-center text-slate-600">
            <FileText className="mx-auto mb-4 text-teal-700" size={32} />
            Chọn đúng lượt khám để kiểm tra chi phí. Tìm kiếm và xem thông tin không tạo hóa đơn.
          </div>
        )}
      </div>
    </main>
  );
}

function VisitPanel({
  id,
  busy,
  setBusy,
  refresh,
}: {
  id: number;
  busy: boolean;
  setBusy: (value: boolean) => void;
  refresh: () => void;
}) {
  const [visit, setVisit] = useState<BillingVisit>();
  const [bills, setBills] = useState<InvoiceDetail[]>([]);
  const [billId, choose] = useState<number>();
  const [insurance, setInsurance] = useState(false);
  const [revision, reload] = useState(0);
  const [error, setError] = useState('');
  const lock = useRef(false);
  const invoice =
    bills.find((b) => b.id === billId) ??
    bills.find((b) => ['PARTIAL', 'DRAFT'].includes(b.status)) ??
    bills.find((b) => b.status === 'PAID') ??
    bills[0];

  useEffect(() => {
    let active = true;
    setVisit(undefined);
    setError('');
    Promise.all([api.search({ encounterId: id, page: 0 }), api.getInvoicesByEncounter(id)])
      .then(([res, list]) => {
        if (!active) return;
        if (
          !res.items[0] ||
          list.some((b) => b.patientId !== res.items[0].patientId || b.encounterId !== id)
        ) {
          setError('Thông tin hóa đơn và lượt khám không khớp. Vui lòng đối soát.');
          return;
        }
        setVisit(res.items[0]);
        setBills(list.sort((a, b) => b.id - a.id));
      })
      .catch((e) => {
        if (active) setError(getErrorMessage(e, 'Không tải được hóa đơn.'));
      });
    return () => {
      active = false;
    };
  }, [id, revision]);

  async function mutate(action: () => Promise<number | undefined>, success: string) {
    if (busy || lock.current) return;
    lock.current = true;
    setBusy(true);
    try {
      choose(await action());
      toast.success(success);
    } catch (e) {
      handleError(e, 'Chưa xác nhận được giao dịch. Kiểm tra lại lịch sử trước khi thử lại.');
    } finally {
      setVisit(undefined);
      reload((n) => n + 1);
      refresh();
      setBusy(false);
      lock.current = false;
    }
  }

  if (error)
    return (
      <div role="alert" className="rounded-xl bg-white p-5">
        {error}{' '}
        <button className={secondary} onClick={() => reload((n) => n + 1)}>
          Tải lại
        </button>
      </div>
    );
  if (!visit)
    return (
      <p role="status" className="p-4">
        Đang tải chi phí…
      </p>
    );
  const review = visit.paymentStatus === 'REVIEW';
  return (
    <section className="min-w-0 space-y-4 rounded-xl border bg-white p-5">
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold">
            {visit.patientName} · {visit.patientCode}
          </h2>
          <p className="mt-1 text-sm">
            {visit.dateOfBirth && time(visit.dateOfBirth)} · {visit.phone}
          </p>
          <p className="text-sm text-slate-600">
            Lượt #{id} · {time(visit.visitDate)} · {visit.departmentName} {visit.doctorName}
          </p>
        </div>
        <button
          className={secondary}
          disabled={busy}
          onClick={() => {
            reload((n) => n + 1);
            refresh();
          }}
        >
          Tải lại
        </button>
      </header>
      {review && (
        <p role="alert" className="rounded-lg bg-amber-50 p-3 text-amber-900">
          Cần đối soát. Kiểm tra dịch vụ, kết quả chỉ định, số lượng, tổng hóa đơn và giao dịch đã ghi
          nhận trước khi thu.
        </p>
      )}
      {visit.missingLines > 0 && !review && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg bg-teal-50 p-4">
          <label>
            <input
              type="checkbox"
              checked={insurance}
              disabled={busy}
              onChange={(e) => setInsurance(e.target.checked)}
            />{' '}
            Áp dụng BHYT
          </label>
          <button
            className={primary}
            disabled={busy}
            onClick={() =>
              mutate(
                async () => (await api.createAutoInvoice(id, insurance)).id,
                'Đã lập hóa đơn. Kiểm tra chi tiết trước khi thu.',
              )
            }
          >
            {visit.paymentStatus === 'INCOMPLETE' ? 'Lập hóa đơn bổ sung' : 'Lập hóa đơn'} (
            {visit.missingLines} khoản)
          </button>
        </div>
      )}
      {bills.length > 1 && (
        <div className="space-y-2">
          <p className="text-sm">
            Tổng các hóa đơn còn hiệu lực {money(visit.netAmount)} · Đã thu {money(visit.paid)}
          </p>
          <select
            aria-label="Chọn hóa đơn"
            className={field + ' w-full'}
            disabled={busy}
            value={invoice?.id}
            onChange={(e) => choose(Number(e.target.value))}
          >
            {bills.map((b) => (
              <option key={b.id} value={b.id}>
                #{b.id} · {labels[b.status]} · {money(b.netAmount)}
              </option>
            ))}
          </select>
        </div>
      )}
      {invoice && (
        <Bill
          key={invoice.id}
          invoice={invoice}
          busy={busy}
          mutate={mutate}
          allowPayment={!review && visit.missingLines === 0}
        />
      )}
    </section>
  );
}

type Operation = (action: () => Promise<number | undefined>, success: string) => Promise<void>;

function Bill({
  invoice: b,
  busy,
  mutate,
  allowPayment,
}: {
  invoice: InvoiceDetail;
  busy: boolean;
  mutate: Operation;
  allowPayment: boolean;
}) {
  const [method, setMethod] = useState('CASH');
  const [ref, setRef] = useState('');
  const received = b.payments.reduce((sum, p) => sum + p.amount, 0);
  const balance = Number((b.netAmount - received).toFixed(2));
  const [amount, setAmount] = useState(String(balance));
  const [print, setPrint] = useState<Payment | 'invoice'>();
  const canPay = allowPayment && ['PARTIAL', 'DRAFT'].includes(b.status) && balance > 0;
  function pay() {
    const value = Number(amount);
    if (!canPay || !/^\d+(\.\d{1,2})?$/.test(amount) || value <= 0 || value > balance)
      return toast.warning('Nhập số tiền dương, tối đa hai chữ số thập phân và không vượt dư nợ.');
    if (method !== 'CASH' && !ref.trim()) return toast.warning('Vui lòng nhập mã giao dịch.');
    if (
      !window.confirm(
        'Xác nhận thu ' + money(value) + ' cho hóa đơn #' + b.id + ' của ' + b.patientName + '?',
      )
    )
      return;
    void mutate(async () => {
      const refNumber = method === 'CASH' ? crypto.randomUUID() : ref.trim();
      return (await api.addPayment(b.id, { amount: value, method, refNumber })).id;
    }, 'Thanh toán thành công!');
  }
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3 border-t pt-4">
        <strong>Hóa đơn #{b.id}</strong>
        <Badge state={b.status} />
        {b.status !== 'CANCELLED' && (
          <button className={secondary + ' ml-auto flex gap-2'} onClick={() => setPrint('invoice')}>
            <Printer size={17} />
            In hóa đơn
          </button>
        )}
      </div>
      <div className="overflow-x-auto">
        <table className="w-full text-right text-sm">
          <thead className="bg-slate-50">
            <tr>
              <th className="p-2 text-left">Dịch vụ</th>
              <th>SL</th>
              <th>Đơn giá</th>
              <th>BHYT</th>
              <th>BN trả</th>
            </tr>
          </thead>
          <tbody>
            {b.lines.map((l) => (
              <tr key={l.id} className="border-b">
                <td className="p-2 text-left">{l.serviceItemName}</td>
                <td>{l.quantity}</td>
                <td>{money(l.unitPrice)}</td>
                <td>{money(l.insuranceAmount)}</td>
                <td>{money(l.patientAmount)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {b.status !== 'CANCELLED' && (
        <div className="space-y-1 rounded-lg bg-slate-50 p-4 text-sm">
          <p>
            Chi phí {money(b.totalAmount)} · BHYT {money(b.totalInsuranceAmount)} · Giảm{' '}
            {money(b.discount)}
          </p>
          <p>
            Người bệnh phải trả {money(b.netAmount)} · Đã thu {money(received)}
          </p>
          <p className="text-lg font-bold text-teal-800">Còn phải thu {money(balance)}</p>
        </div>
      )}
      {b.payments.length > 0 && (
        <div className="space-y-2">
          <h3 className="font-semibold">Lịch sử thu tiền</h3>
          {b.payments.map((p) => (
            <div
              key={p.id}
              className="flex flex-wrap items-center justify-between gap-2 border-b pb-2 text-sm"
            >
              <div className="min-w-0 break-all">
                {time(p.paidAt)} · {methodNames[p.method] ?? p.method} ·{' '}
                <strong>{money(p.amount)}</strong>
                <br />
                {p.refNumber}
              </div>
              <button className={secondary} onClick={() => setPrint(p)}>
                In biên lai #{p.id}
              </button>
            </div>
          ))}
        </div>
      )}
      {canPay && (
        <div className="flex flex-wrap items-end gap-3">
          <label className="flex min-w-0 flex-1 flex-col gap-1 text-sm">
            Số tiền thu
            <input
              className={field}
              type="number"
              step="0.01"
              min="0.01"
              max={balance}
              value={amount}
              disabled={busy}
              onChange={(e) => setAmount(e.target.value)}
            />
          </label>
          <select
            aria-label="Phương thức"
            className={field}
            disabled={busy}
            value={method}
            onChange={(e) => {
              setMethod(e.target.value);
              setRef('');
            }}
          >
            {Object.entries(methodNames).map(([key, text]) => (
              <option key={key} value={key}>
                {text}
              </option>
            ))}
          </select>
          {method !== 'CASH' && (
            <input
              aria-label="Mã giao dịch"
              placeholder="Mã giao dịch"
              className={field}
              maxLength={100}
              disabled={busy}
              value={ref}
              onChange={(e) => setRef(e.target.value)}
            />
          )}
          <button className={primary} disabled={busy} onClick={pay}>
            Xác nhận Thu tiền
          </button>
        </div>
      )}
      {b.status === 'DRAFT' && !b.payments.length && (
        <button
          className="text-sm text-red-700 underline"
          disabled={busy}
          onClick={() => {
            if (window.confirm('Hủy hóa đơn nháp #' + b.id + '? Bạn có thể lập lại sau khi kiểm tra.'))
              void mutate(async () => {
                await api.deleteInvoice(b.id);
                return undefined;
              }, 'Đã hủy hóa đơn nháp.');
          }}
        >
          Hủy hóa đơn nháp
        </button>
      )}
      {print && (
        <Receipt
          invoice={b}
          payment={print === 'invoice' ? undefined : print}
          close={() => setPrint(undefined)}
        />
      )}
    </div>
  );
}
