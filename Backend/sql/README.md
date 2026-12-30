# MySQL 8.4 • Task 26 và 27

## Máy mới, chỉ dùng dữ liệu mẫu

Từ thư mục Backend, vào MySQL bằng tài khoản có quyền tạo schema. Thay username bằng tài khoản trên máy. Chọn tên mới nếu hospital_demo đã tồn tại. Dừng nếu CREATE DATABASE báo lỗi.

```powershell
mysql -u root -p
```

```sql
CREATE DATABASE hospital_demo CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE hospital_demo;
SOURCE sql/27-baseline.sql
SOURCE sql/27-demo.sql
SOURCE sql/27-audit.sql
```

Trong Workbench, chọn đúng schema trống rồi mở và chạy từng file theo thứ tự. Baseline đã bao gồm các thay đổi của Task 23, 25, 26. Chỉ nạp 27-demo.sql vào schema thử mới. Các ID trong file cố định. Mật khẩu mẫu công khai là `Demo-Only-Hospital-27` cho demo_admin, demo_desk, demo_doctor, demo_doctor2, demo_patient, demo_patient2, demo_pharma và demo_tech. Không dùng các tài khoản này trên hệ thống vận hành.

Từ thư mục gốc, trên máy chưa có cấu hình, chạy lệnh sau và nhập mật khẩu MySQL khi được hỏi. Có thể truyền -User và -Port để đổi tài khoản hoặc cổng. Script từ chối ghi đè cấu hình đã có.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\init-hospital-local.ps1 -Database hospital_demo
Set-Location Backend
.\mvnw.cmd spring-boot:run
```

Mở terminal khác ở thư mục gốc, chạy `npm.cmd --prefix Frontend ci` rồi `npm.cmd --prefix Frontend run dev`. Mở http://localhost:5173 và thử đặt lịch bằng demo_patient. Dùng demo_desk để tiếp nhận lịch đúng ngày.

## Database cũ

Không chạy baseline và seed. Sao lưu trước khi nâng cấp. Với database đã hoàn thành Task 25, kiểm tra `SELECT DATABASE();`, chạy 27-audit.sql và hai truy vấn đầu của 26-reception.sql. Nếu trùng appointment_id hoặc trùng bác sĩ và giờ đang SCHEDULED, cần xác minh nguồn trước khi tạo khóa duy nhất. Khi không có các xung đột đó, chạy 26-reception.sql. Chạy lại audit sau nâng cấp. Script chỉ thêm chỉ mục còn thiếu theo tên. DDL có thể tự commit trên MySQL. Với phiên bản cũ hơn Task 25, cần áp dụng phần kích hoạt, token, giới hạn đăng nhập và 25-payment-reference.sql trước.

## Cấu hình

Spring đọc Backend/.hospital-local.properties khi chạy từ Backend hoặc thư mục gốc. Tệp này và Frontend/.env.local được Git bỏ qua. Ký tự escape trong properties không phải mã hóa. Không chia sẻ các tệp này. Khi triển khai, dùng biến môi trường hoặc kho bí mật của máy chủ.

| Biến | Nội dung |
|---|---|
| SPRING_DATASOURCE_URL | JDBC URL của schema đích |
| SPRING_DATASOURCE_USERNAME, SPRING_DATASOURCE_PASSWORD | Tài khoản ứng dụng và mật khẩu |
| HOSPITAL_JWT_SECRET | Chuỗi ngẫu nhiên mạnh, tối thiểu 32 byte. Dùng cùng giá trị trên các instance cùng môi trường |
| HOSPITAL_CORS_ORIGINS | Danh sách origin, cách nhau bằng dấu phẩy. Mặc định http://localhost:5173 |
| SERVER_PORT | Mặc định 8080 |
| VITE_API_BASE_URL | URL API gồm /api. Đặt trong Frontend/.env.local theo .env.example rồi khởi động lại Vite hoặc build lại |

Nếu mật khẩu từng vào Git, hãy thay tại MySQL và cập nhật cấu hình tương ứng. Thay khóa JWT khiến token ký bằng khóa cũ hết hiệu lực. Không đưa bí mật vào VITE_* vì trình duyệt đọc được.

## Kiểm thử tự động

Để trống 8080 và 5173. Từ thư mục gốc chạy `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\test-hospital.ps1 -Browser`. MySQL tạm dùng schema hm26_test riêng với ddl-auto=none. ReceptionIT làm sạch dữ liệu thử giữa các bài nên chỉ chạy trên schema tạm do script tạo. Các bài test khác và trình duyệt có schema độc lập.

## Bổ sung vai trò kỹ thuật viên cho database cũ

Trong schema đang sử dụng, chạy riêng file `28-technician-role.sql` nếu danh mục thiếu TECHNICIAN. Script không gán quyền cho tài khoản có sẵn. Tải lại trang Nhân sự, chọn Kỹ thuật viên và khoa tương ứng. Không nạp lại 27-demo.sql vào schema cũ.
