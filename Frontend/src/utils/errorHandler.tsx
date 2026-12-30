import { isAxiosError } from 'axios';
import { toast } from 'react-toastify';

export function getErrorMessage(error: unknown, fallback = 'Đã xảy ra lỗi. Vui lòng thử lại.'): string {
  if (!isAxiosError<unknown>(error)) return fallback;
  const response = error.response;
  if (!response || response.status < 400 || response.status >= 500) return fallback;
  const data = response.data;
  const message = data && typeof data === 'object' && 'message' in data ? data.message : data;
  if (typeof message !== 'string') return fallback;
  const text = message.trim();
  return text && text.length <= 300 && !text.includes('<') ? text : fallback;
}

export function handleError(error: unknown, fallback?: string) {
  toast.error(getErrorMessage(error, fallback));
}
