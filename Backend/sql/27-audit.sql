-- Đối soát chỉ đọc. Không xuất tên bệnh nhân, số điện thoại hoặc mật khẩu.
SELECT status, COUNT(*) AS missing_assignment FROM appointment
 WHERE doctor_id IS NULL OR department_id IS NULL GROUP BY status;

SELECT department_id, DATE(visit_date) AS visit_day, queue_number, COUNT(*) AS duplicate_count
FROM encounter WHERE department_id IS NOT NULL AND queue_number IS NOT NULL
GROUP BY department_id, DATE(visit_date), queue_number HAVING COUNT(*) > 1;

SELECT doctor_id, scheduled_at, COUNT(*) AS duplicate_count FROM appointment
 WHERE status <> 'CANCELLED' AND doctor_id IS NOT NULL
 GROUP BY doctor_id, scheduled_at HAVING COUNT(*) > 1;

SELECT COUNT(*) AS patient_slot_conflicts FROM (
 SELECT patient_id,scheduled_at FROM appointment WHERE status='SCHEDULED'
 GROUP BY patient_id,scheduled_at HAVING COUNT(*)>1
) slots;

-- Cộng theo đơn và thuốc ở từng phía trước khi JOIN để tránh nhân số lượng.
WITH prescribed AS (
 SELECT prescription_id, drug_id, SUM(quantity) AS ordered_qty
 FROM prescription_item GROUP BY prescription_id, drug_id
), issued AS (
 SELECT d.prescription_id, b.drug_id, SUM(i.quantity) AS issued_qty
 FROM dispense d JOIN dispense_item i ON i.dispense_id=d.id
 JOIN drug_batch b ON b.id=i.drug_batch_id
 WHERE d.status='COMPLETED' GROUP BY d.prescription_id, b.drug_id
)
SELECT i.prescription_id, i.drug_id, COALESCE(p.ordered_qty,0) AS ordered_qty,
 i.issued_qty, i.issued_qty - COALESCE(p.ordered_qty,0) AS excess
FROM issued i LEFT JOIN prescribed p USING(prescription_id,drug_id)
WHERE i.issued_qty>COALESCE(p.ordered_qty,0)
ORDER BY i.prescription_id,i.drug_id;

SELECT COUNT(*) AS negative_batches FROM drug_batch WHERE quantity_on_hand < 0;
SELECT COUNT(*) AS orphan_dispense_items FROM dispense_item di
LEFT JOIN dispense d ON di.dispense_id=d.id LEFT JOIN drug_batch b ON b.id=di.drug_batch_id
WHERE d.id IS NULL OR b.id IS NULL;

-- Nhật ký xuất có dữ liệu cũ khác quy ước dấu. So sánh từng phiếu và lô.
SELECT COUNT(*) AS positive_out_rows FROM stock_transaction
WHERE txn_type='OUT' AND quantity>0;

WITH issued AS (
 SELECT di.dispense_id,di.drug_batch_id,SUM(di.quantity) AS qty
 FROM dispense_item di JOIN dispense d ON di.dispense_id=d.id
 WHERE d.status='COMPLETED' GROUP BY di.dispense_id,di.drug_batch_id
), logged AS (
 SELECT reference_id AS dispense_id,drug_batch_id,SUM(ABS(quantity)) AS qty
 FROM stock_transaction WHERE reference_type='DISPENSE' AND txn_type='OUT'
 GROUP BY reference_id,drug_batch_id
), pairs AS (
 SELECT dispense_id,drug_batch_id FROM issued UNION SELECT dispense_id,drug_batch_id FROM logged
)
SELECT p.dispense_id,p.drug_batch_id,COALESCE(i.qty,0) AS dispensed,COALESCE(l.qty,0) AS logged_out
FROM pairs p LEFT JOIN issued i USING(dispense_id,drug_batch_id)
LEFT JOIN logged l USING(dispense_id,drug_batch_id)
WHERE COALESCE(i.qty,0)<>COALESCE(l.qty,0);

-- Đối chiếu giả định không có tồn đầu kỳ ngoài nhật ký. Không tự cập nhật tồn.
WITH ledger AS (
 SELECT drug_batch_id,SUM(CASE WHEN txn_type='OUT' THEN -ABS(quantity) ELSE quantity END) AS balance
 FROM stock_transaction GROUP BY drug_batch_id
)
SELECT b.id AS batch_id,b.quantity_on_hand,COALESCE(l.balance,0) AS ledger_balance,
 b.quantity_on_hand-COALESCE(l.balance,0) AS gap
FROM drug_batch b LEFT JOIN ledger l ON b.id=l.drug_batch_id
WHERE b.quantity_on_hand<>COALESCE(l.balance,0);
