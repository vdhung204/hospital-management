export const money = (value: number) =>
  value.toLocaleString('vi-VN', { maximumFractionDigits: 2 }) + ' đ';
export const time = (v: string) => v.slice(0, 10).split('-').reverse().join('/') + ' ' + v.slice(11, 16);
export const methodNames: Record<string, string> = {
  CASH: 'Tiền mặt',
  TRANSFER: 'Chuyển khoản',
  CARD: 'Thẻ',
};
