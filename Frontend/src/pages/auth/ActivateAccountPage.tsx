import { useRef, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { isAxiosError } from 'axios';
import { toast } from 'react-toastify';
import axiosClient from '@/api/axiosClient';

export default function ActivateAccountPage() {
  const navigate = useNavigate();
  const busy = useRef(false);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy.current) return;
    const form = new FormData(event.currentTarget);
    const username = String(form.get('username') ?? '').trim();
    const activationCode = String(form.get('code') ?? '').trim();
    const newPassword = String(form.get('password') ?? '');
    if (!username || !/^[0-9]{8}$/.test(activationCode))
      return setError('Nhập tên đăng nhập và mã gồm 8 chữ số.');
    if (!newPassword.trim() || [...newPassword].length < 15 ||
        new TextEncoder().encode(newPassword).length > 72)
      return setError('Mật khẩu cần ít nhất 15 ký tự và tối đa 72 byte UTF-8.');
    if (newPassword !== form.get('confirm')) return setError('Mật khẩu xác nhận chưa khớp.');
    busy.current = true;
    setSending(true);
    setError('');
    try {
      await axiosClient.post('/auth/activate', { username, activationCode, newPassword });
      toast.success('Kích hoạt thành công. Hãy đăng nhập bằng mật khẩu vừa đặt.');
      navigate('/login', { replace: true });
    } catch (err) {
      const status = isAxiosError(err) ? err.response?.status : undefined;
      if (status === 400) {
        setError('Thông tin kích hoạt không hợp lệ hoặc mã đã hết hạn.');
      } else if (status === 429) {
        setError('Bạn đã gửi quá nhiều yêu cầu. Vui lòng thử lại sau.');
      } else {
        setError('Chưa xác nhận được kết quả. Hãy thử đăng nhập trước khi gửi lại.');
      }
    } finally {
      busy.current = false;
      setSending(false);
    }
  }

  const field = 'mt-1 block w-full rounded-lg border p-3';
  return (
    <main className="grid min-h-screen place-items-center bg-slate-50 p-4">
      <form onSubmit={submit} className="w-full max-w-md space-y-4 rounded-2xl bg-white p-7 shadow">
        <h1 className="text-2xl font-bold text-teal-800">Kích hoạt tài khoản</h1>
        <label className="block">Tên đăng nhập
          <input name="username" autoComplete="username" required className={field} />
        </label>
        <label className="block">Mã kích hoạt
          <input name="code" type="text" inputMode="numeric" autoComplete="one-time-code"
            pattern="[0-9]{8}" maxLength={8} required className={field} />
        </label>
        <label className="block">Mật khẩu mới
          <input name="password" type="password" autoComplete="new-password" required className={field} />
        </label>
        <p className="text-sm text-slate-600">Ít nhất 15 ký tự, tối đa 72 byte UTF-8.</p>
        <label className="block">Nhập lại mật khẩu
          <input name="confirm" type="password" autoComplete="new-password" required className={field} />
        </label>
        {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
        <button disabled={sending} className="w-full rounded-lg bg-teal-700 p-3 font-bold text-white disabled:opacity-50">
          {sending ? 'Đang xử lý…' : 'Kích hoạt'}
        </button>
        <Link className="block text-center text-blue-700" to="/login">Về trang đăng nhập</Link>
      </form>
    </main>
  );
}
