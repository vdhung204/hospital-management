-- Bổ sung danh mục cho database cũ. Không cấp quyền cho tài khoản nào.
INSERT INTO role (code, name)
SELECT 'TECHNICIAN', 'Kỹ thuật viên'
WHERE NOT EXISTS (SELECT 1 FROM role WHERE code = 'TECHNICIAN');
