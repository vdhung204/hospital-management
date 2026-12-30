// LocalDateTime do API trả về là giờ bệnh viện, không kèm độ lệch UTC.
const day = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit',
});
export const hospitalToday = () => day.format(new Date());
