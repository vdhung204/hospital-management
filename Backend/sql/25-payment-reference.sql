-- Chọn đúng schema trước khi chạy. Không thay đổi các phiếu cũ có ref_number NULL.
-- Nếu có mã trùng, đối soát các dòng sau trước khi thêm chỉ mục.
SELECT UPPER(TRIM(ref_number)) AS normalized_ref, COUNT(*) AS occurrences
FROM payment WHERE ref_number IS NOT NULL
GROUP BY UPPER(TRIM(ref_number)) HAVING COUNT(*) > 1;

SET @has_unique_ref = EXISTS (
    SELECT index_name FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'payment' AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'ref_number' AND MAX(sub_part) IS NULL
);
SET @ddl = IF(@has_unique_ref, 'SELECT 1',
    'ALTER TABLE payment ADD CONSTRAINT uk_payment_ref_number UNIQUE (ref_number)');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;
