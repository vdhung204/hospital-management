-- MySQL 8.4. Chỉ đọc. Chọn đúng schema demo trong Workbench trước khi chạy.
SELECT DATABASE() AS schema_dang_chon;
-- Tìm E theo tên, ngày khám, bác sĩ và thời điểm vừa kiểm thử.
SELECT e.id AS E, e.visit_date, p.full_name, e.doctor_id, e.status,
       e.appointment_id AS A, a.status AS trang_thai_lich
FROM encounter e JOIN patient p ON p.id = e.patient_id
LEFT JOIN appointment a ON a.id = e.appointment_id
WHERE p.patient_code = 'DEMO-P1'
ORDER BY e.id DESC LIMIT 10;

-- Thay 0 bằng E của lượt vừa kiểm tra rồi chạy lại từ WITH.
-- Mỗi dòng tương ứng một lượt, một hóa đơn và một đơn thuốc.
WITH ca AS (SELECT 0 AS E)
SELECT e.id AS E, e.status AS luot_kham, i.id AS I, i.status AS hoa_don,
       i.net_amount, (SELECT COUNT(*) FROM payment t WHERE t.invoice_id=i.id) AS so_lan_thu,
       (SELECT SUM(t.amount) FROM payment t WHERE t.invoice_id=i.id) AS da_thu,
       r.id AS R, r.status AS don_thuoc,
       (SELECT COUNT(*) FROM dispense d WHERE d.prescription_id=r.id) AS so_lan_cap
FROM ca JOIN encounter e ON e.id=ca.E
LEFT JOIN invoice i ON i.encounter_id=e.id
LEFT JOIN prescription r ON r.encounter_id=e.id;

-- Kiểm tra tồn trước và sau khi cấp.
SELECT batch_number, quantity_on_hand FROM drug_batch WHERE batch_number='DEMO-B1';
