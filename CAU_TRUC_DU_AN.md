# Cấu trúc và kế hoạch hoàn thiện Hospital Management System

**Phạm vi** · 19/12/2026 · Quản lý khám ngoại trú, gồm giao diện nhân viên và bệnh nhân, REST API, backend và MySQL. Không bao gồm chatbot.

**Kết luận** · Có thể chạy thử trên máy phát triển. Trước khi dùng dữ liệu thật, ưu tiên kiểm soát quyền truy cập hồ sơ, cách tạo tài khoản và tính đúng đắn của cấp thuốc. Để bàn giao bản demo, cần sửa lỗi build và chuẩn bị database mẫu có thể khởi tạo lại.

[1. Tổng thể](#tong-the) · [2. Frontend](#frontend) · [3. Backend](#backend) · [4. API](#api) · [5. Database](#database) · [6. Luồng nghiệp vụ](#luong) · [7. Việc cần sửa](#sua) · [8. Kiểm tra](#kiem-tra)

<a id="tong-the"></a>
## 1. Tổng thể dự án

Ứng dụng dùng kiến trúc client–server. Frontend là ứng dụng React một trang (SPA). Backend là một ứng dụng Spring Boot triển khai chung các phân hệ, tổ chức theo lớp. Trình duyệt trao đổi JSON qua HTTP với backend. Backend đọc và ghi MySQL.

```text
Trình duyệt
  └─ React + TypeScript + Tailwind CSS                 localhost:5173
       └─ Trang → hàm trong services → Axios
            │  HTTP /api/...  ·  JSON  ·  Bearer JWT
            ▼
     Tomcat + Spring Boot                              localhost:8080
       ├─ Spring Security → xác thực → kiểm tra quyền
       ├─ Controller → Service → Repository
       └─ JPA / Hibernate → JDBC
            ▼
     MySQL 8.4 · hospital_mis                          localhost:3306
```

Mũi tên mô tả đường đi của yêu cầu. Dữ liệu trả về đi theo chiều ngược lại. Bước kiểm tra quyền hiện cần hoàn thiện ở cấp nghiệp vụ, xem mục 7.

| Vị trí | Vai trò | Bắt đầu đọc từ đâu |
|---|---|---|
| [Frontend](Frontend/) | Giao diện, điều hướng, gọi API | [main.tsx](Frontend/src/main.tsx) → [App.tsx](Frontend/src/App.tsx) |
| [Backend](Backend/) | API, xử lý nghiệp vụ, truy cập dữ liệu | [HospitalMisApplication.java](Backend/src/main/java/com/hospital/hospitalmis/HospitalMisApplication.java) |
| MySQL trên máy | Lưu tài khoản, hồ sơ, thuốc, hóa đơn | [application.properties](Backend/src/main/resources/application.properties) chỉ chứa cấu hình kết nối |
| [BaoCao](BaoCao/) | Tài liệu đi kèm | Không tham gia quá trình chạy ứng dụng |
| [README.md](README.md) | Giới thiệu dự án | Phần cài đặt còn thiếu hướng dẫn chi tiết |

**Quy mô đã đối chiếu** · 20 lớp controller, 108 khai báo ánh xạ HTTP trong controller và 35 bảng trên MySQL cục bộ. Số ánh xạ được đếm từ mã nguồn, chưa phản ánh số API đã kiểm thử thành công.

<a id="frontend"></a>
## 2. Frontend — giao diện và điều hướng

[package.json](Frontend/package.json) khai báo React 19, TypeScript 5.9, Rolldown Vite 7, Tailwind CSS 3, React Router 7, Axios, Recharts, Lucide và React Toastify. [vite.config.ts](Frontend/vite.config.ts) đặt bí danh `@` trỏ tới `src`.

```text
Frontend/
├── package.json, package-lock.json    Lệnh npm và phiên bản thư viện
├── vite.config.ts                     Cấu hình công cụ chạy và build
├── public/                            Tệp tĩnh
└── src/
    ├── main.tsx → App.tsx             Khởi tạo React và khai báo route
    ├── layout/                        Khung giao diện dùng chung
    ├── config/menuConfig.ts           Cấu hình menu
    ├── pages/                         Màn hình theo nghiệp vụ
    ├── components/                    Thành phần giao diện và bảo vệ route
    ├── services/                      Hàm gọi API theo phân hệ
    ├── api/                           Axios dùng chung và một client bệnh nhân riêng
    ├── types/                         Kiểu dữ liệu TypeScript
    ├── utils/                         Hàm tiện ích
    └── assets/, styles/, index.css     Tài nguyên và kiểu hiển thị
```

### 2.1. Từ địa chỉ trên trình duyệt đến mã nguồn

[App.tsx](Frontend/src/App.tsx) dùng [MainLayoutV2](Frontend/src/layout/MainLayoutV2.tsx) cho nhân viên và [PatientLayout](Frontend/src/layout/PatientLayout.tsx) cho bệnh nhân. Xem [ProtectedRouter](Frontend/src/components/ProtectedRouter.tsx) để hiểu giới hạn điều hướng theo vai trò. Menu và route cần được kiểm tra riêng khi thêm màn hình.

| Địa chỉ tiêu biểu | Màn hình trong `Frontend/src/pages/` | File gọi API cần xem trong `services/` |
|---|---|---|
| `/login` | `auth/LoginPage.tsx` | `authService.ts` |
| `/dashboard` | `admin/DashboardPage.tsx` | `dashboardService.ts` |
| `/reception/patients` | `reception/PatientPage.tsx` | `patientService.ts` |
| `/reception/appointments` | `reception/AppointmentPage.tsx` | `appointmentService.ts` |
| `/reception/billing` | `cashier/CashierPage.tsx` | `billingService.ts` |
| `/doctor/queue`, `/doctor/exam/:id` | `doctor/DoctorQueuePage.tsx`, `doctor/MedicalExamPage.tsx` | `encounterService.ts`, `medicalService.ts` |
| `/technician/worklist` | `technician/TechnicianPage.tsx` | `technicianService.ts` |
| `/pharmacy`, `/inventorys`, `/inventory/inbound` | `pharmacy/PharmacyPage.tsx`, `PharmacyInventoryPage.tsx`, `InboundPage.tsx` | `pharmacyService.ts`, `inventoryService.ts` |
| `/admin/staffs`, `/admin/services` | `manager/StaffPage.tsx`, `manager/ServiceManagementPage.tsx` | `staffService.ts`, `serviceItemService.ts` |
| `/admin/auditlogs`, `/admin/departments` | `admin/AdminAuditLogPage.tsx`, `admin/AdminDepartmentPage.tsx` | `adminService.ts`, `departmentService.ts` |
| `/portal/history/:id` | `portal/PortalHistoryDetail.tsx` | `encounterService.ts` |

### 2.2. Hai file có tên gần giống nhau

- [services/patientService.ts](Frontend/src/services/patientService.ts) được [PatientPage.tsx](Frontend/src/pages/reception/PatientPage.tsx) sử dụng ở màn hình lễ tân. Hàm `getAll` lấy bệnh nhân qua `GET /api/patients`. Hàm `create` lại gọi API đăng ký tài khoản bệnh nhân. Đây là nơi cần xem khi sửa thao tác thêm bệnh nhân hiện tại.
- [api/PatientService.ts](Frontend/src/api/PatientService.ts) dùng Axios trực tiếp với URL cố định và tạo hồ sơ qua `POST /api/patients`. [Patients.tsx](Frontend/src/pages/patients/Patients.tsx) nhập file này. Một số modal còn dùng kiểu `PatientPayload` từ đây. Kiểm tra các nơi sử dụng trước khi gộp hoặc xóa.
- [api/axiosClient.ts](Frontend/src/api/axiosClient.ts) đặt URL gốc `http://localhost:8080/api`, định dạng JSON và tự gắn token từ `localStorage` vào header `Authorization` khi có. Chỉ các lời gọi qua instance này mới tự nhận interceptor đó.

<a id="backend"></a>
## 3. Backend — xử lý nghiệp vụ

[pom.xml](Backend/pom.xml) cấu hình Java 21, Spring Boot 3.5.7, Spring Web MVC, Spring Security, JJWT, Spring Data JPA, MySQL Connector/J, Lombok, Springdoc OpenAPI và Spring Boot Test. Dùng Maven Wrapper trong thư mục Backend.

Thư mục Java gốc là [com/hospital/hospitalmis](Backend/src/main/java/com/hospital/hospitalmis/).

| Thư mục | Trách nhiệm | Ví dụ |
|---|---|---|
| [config](Backend/src/main/java/com/hospital/hospitalmis/config/) | Cấu hình tài liệu API | `OpenApiConfig` |
| [security](Backend/src/main/java/com/hospital/hospitalmis/security/) | Xác thực, token, CORS, mật khẩu BCrypt, phiên stateless | `SecurityConfig`, `JwtAuthenticationFilter`, `JwtUtil` |
| [controller](Backend/src/main/java/com/hospital/hospitalmis/controller/) | Nhận HTTP, đọc tham số và trả kết quả | `PatientPortalController` |
| [dto](Backend/src/main/java/com/hospital/hospitalmis/dto/) | Kiểu dữ liệu nhận vào và trả về qua API | `PatientRegisterRequest`, `LoginResponse` |
| [service](Backend/src/main/java/com/hospital/hospitalmis/service/) | Quy tắc nghiệp vụ, điều phối giao dịch | `BillingService`, `EncounterDetailService` |
| [service/impl](Backend/src/main/java/com/hospital/hospitalmis/service/impl/) | Lớp triển khai của một số interface nghiệp vụ | `AppointmentServiceImpl`, `DispenseServiceImpl` |
| [repository](Backend/src/main/java/com/hospital/hospitalmis/repository/) | Truy vấn, đọc và lưu dữ liệu bằng JPA | `EncounterRepository`, `DrugBatchRepository` |
| [entity](Backend/src/main/java/com/hospital/hospitalmis/entity/) | Ánh xạ đối tượng Java với bảng và quan hệ | `Patient`, `Encounter`, `Invoice` |
| [exception](Backend/src/main/java/com/hospital/hospitalmis/exception/) | Xử lý ngoại lệ tập trung | `GlobalExceptionHandler` |

**Cách lần theo mã nguồn** · Tìm đường dẫn trong controller, mở phương thức service được gọi, rồi xem repository và entity tương ứng. Nếu service là interface, mở phần triển khai trong `service/impl`. DTO quyết định dữ liệu khách hàng gửi hoặc nhận. Entity mô tả dữ liệu lưu dưới database.

<a id="api"></a>
## 4. Bản đồ REST API

Các đường dẫn dưới đây đã bao gồm `/api`. Khi dùng `axiosClient`, chỉ truyền phần sau `/api`. Các tên controller trong bảng được viết gọn bằng cách bỏ hậu tố `Controller`. Xem [toàn bộ controller](Backend/src/main/java/com/hospital/hospitalmis/controller/) hoặc mở [Swagger UI](http://localhost:8080/swagger-ui/index.html) khi backend chạy.

| Nghiệp vụ | Controller | API tiêu biểu |
|---|---|---|
| Đăng nhập, đăng ký | Auth | `POST /api/auth/login`, `POST /api/auth/register/patient` |
| Bệnh nhân, bảo hiểm | Patient, InsuranceCard | `/api/patients`, `/api/patients/{patientId}/insurance-cards` |
| Lịch hẹn | Appointment | `GET /api/appointments/doctors/{doctorId}/slots`, `POST /api/appointments/{id}/check-in` |
| Khám bệnh | Encounter | `POST /api/encounters`, `GET /api/encounters/{id}/detail` |
| Chỉ định, kết quả | ClinicalOrder | `POST /api/encounters/{encounterId}/orders`, `POST /api/orders/items/{itemId}/lab-results` |
| Danh mục kỹ thuật | LabTest, ImagingProcedure, ServiceItem | `/api/lab-tests`, `/api/imaging-procedures`, `/api/service-items` |
| Đơn thuốc, cấp phát | Prescription, Dispense | `POST /api/encounters/{encounterId}/prescriptions`, `POST /api/dispenses` |
| Thuốc, lô, nhập kho | Drug, DrugBatch, Inventory | `/api/drugs`, `/api/drug-batches`, `POST /api/inventory/import` |
| Hóa đơn, thu tiền | Billing | `POST /api/encounters/{encounterId}/invoices/auto`, `POST /api/invoices/{id}/payments` |
| Khoa, nhân viên | Department, Staff | `/api/departments`, `/api/staffs` |
| Báo cáo và nhật ký | Dashboard, AuditLog | `/api/dashboard`, `/api/admin/audit-logs` |
| Cổng bệnh nhân | PatientPortal | `GET /api/portal/encounters`, `POST /api/portal/appointments`, `PUT /api/portal/account/profile` |

<a id="database"></a>
## 5. Database — 35 bảng của `hospital_mis`

| Nhóm | Bảng | Ý nghĩa |
|---|---|---|
| Tài khoản và quyền (5) | `user_account`, `role`, `permission`, `user_role`, `role_permission` | Tài khoản, vai trò, quyền và bảng liên kết |
| Tổ chức (2) | `department`, `staff` | Khoa và nhân viên |
| Bệnh nhân và bảo hiểm (3) | `patient`, `insurance_card`, `insurance_claim` | Hồ sơ, thẻ và yêu cầu bảo hiểm |
| Tiếp nhận (2) | `appointment`, `encounter` | Lịch dự kiến và lượt khám thực tế |
| Bệnh án (3) | `clinical_note`, `encounter_diagnosis`, `icd10_code` | Ghi chú, chẩn đoán và mã bệnh |
| Chỉ định (4) | `clinical_order`, `clinical_order_item`, `lab_result`, `imaging_result` | Phiếu chỉ định, từng mục và kết quả |
| Danh mục và giá (4) | `lab_test`, `imaging_procedure`, `service_item`, `tariff` | Xét nghiệm, kỹ thuật hình ảnh, dịch vụ và giá |
| Kê đơn và cấp thuốc (4) | `prescription`, `prescription_item`, `dispense`, `dispense_item` | Lượng kê và lượng thực cấp |
| Kho (3) | `drug`, `drug_batch`, `stock_transaction` | Thuốc, lô có hạn dùng và biến động tồn |
| Tài chính (3) | `invoice`, `invoice_line`, `payment` | Hóa đơn, chi tiết và từng lần thu |
| Vận hành (2) | `audit_log`, `notification` | Nhật ký và thông báo |

### 5.1. Các mối liên hệ cần nhớ

Sơ đồ sau mô tả quan hệ nghiệp vụ. Mũi tên có thể biểu diễn bước xử lý trong ứng dụng, không đảm bảo có khóa ngoại tương ứng trong MySQL.

```text
patient ── đặt lịch ──> appointment ── tiếp nhận ──> encounter
patient ─────────────────── khám trực tiếp ────────> encounter
                                                      │
    ┌─────────────────────────────────────────────────┘
    ├─ clinical_note + encounter_diagnosis → icd10_code
    ├─ clinical_order → clinical_order_item → lab_result / imaging_result
    ├─ prescription → prescription_item → drug
    │       └─ dispense → dispense_item → drug_batch → drug
    │                                       └─ stock_transaction
    └─ invoice → invoice_line
           └─ payment
```

- **Lịch hẹn và lượt khám** có vòng đời khác nhau. Khi check-in, lịch chuyển thành `COMPLETED` trong khi lượt khám mới mang trạng thái `WAITING`. Không dùng trạng thái lịch để kết luận bệnh nhân đã khám xong.
- **Đơn và phiếu cấp phát** cần đối chiếu theo từng cặp đơn–thuốc. Cộng số lượng ở `prescription_item` và tổng lượng đã cấp qua `dispense_item → drug_batch` riêng trước khi so sánh. Một đơn có nhiều phiếu chưa đủ để kết luận cấp vượt.
- **Hóa đơn và thanh toán** cần đối chiếu tổng các lần thu hợp lệ với `invoice.net_amount`. `invoice_line` giải thích các khoản thu, `payment` ghi nhận từng lần thanh toán.

### 5.2. Khởi tạo môi trường mới

[application.properties](Backend/src/main/resources/application.properties) đang đặt `spring.jpa.hibernate.ddl-auto=none`. Hibernate không tự tạo bảng. Bản mã nguồn đã xem chưa có script khởi tạo MySQL hoặc migration cho hệ thống. Máy hiện tại đã có database. Máy mới cần schema và dữ liệu danh mục, vai trò mẫu. Không đưa bản sao hồ sơ thật, mật khẩu hoặc token vào Git.

<a id="luong"></a>
## 6. Lần theo ba luồng nghiệp vụ

### 6.1. Bệnh nhân mở chi tiết lịch sử khám

1. [PortalHistoryDetail.tsx](Frontend/src/pages/portal/PortalHistoryDetail.tsx) lấy `id` từ route `/portal/history/:id`.
2. [encounterService.ts](Frontend/src/services/encounterService.ts) gọi `getDetailForPatient` qua `axiosClient`. Trình duyệt gửi `GET /api/portal/encounters/{id}`.
3. [PatientPortalController.java](Backend/src/main/java/com/hospital/hospitalmis/controller/PatientPortalController.java) nhận yêu cầu. Phương thức lấy danh sách gọi `getCurrentPatientId()`, còn phương thức lấy chi tiết chuyển trực tiếp mã lượt khám sang service.
4. [EncounterDetailService.java](Backend/src/main/java/com/hospital/hospitalmis/service/EncounterDetailService.java) đọc lượt khám bằng [EncounterRepository](Backend/src/main/java/com/hospital/hospitalmis/repository/EncounterRepository.java), tổng hợp thông tin và trả về `EncounterDetailResponse`.
5. React nhận JSON và hiển thị chi tiết. Nếu cần bổ sung một trường, kiểm tra DTO trả về, chỗ gán dữ liệu trong service, kiểu TypeScript và component hiển thị. Nếu sửa quyền xem, thực thi ở backend trước khi trả dữ liệu.

### 6.2. Đặt lịch và tiếp nhận

- Cổng bệnh nhân gọi `POST /api/portal/appointments`. Controller lấy bệnh nhân từ tài khoản hiện tại rồi gọi `appointmentService.create`.
- [AppointmentServiceImpl](Backend/src/main/java/com/hospital/hospitalmis/service/impl/AppointmentServiceImpl.java) lưu `appointment` ở trạng thái `SCHEDULED`. Việc hiển thị giờ trống và ghi nhận lịch là hai thao tác khác nhau.
- Khi lễ tân check-in, service kiểm tra trạng thái, lấy số thứ tự lớn nhất theo khoa trong ngày rồi cộng một, tạo `encounter` và cập nhật lịch. Cần đảm bảo các bước này vẫn đúng khi hai quầy thao tác cùng lúc.

### 6.3. Khám, tính tiền và cấp thuốc

- Bác sĩ ghi nhận thông tin vào lượt khám, tạo chỉ định nếu cần. Kỹ thuật viên nhập kết quả theo từng mục chỉ định. Đơn thuốc gắn với lượt khám.
- [BillingService](Backend/src/main/java/com/hospital/hospitalmis/service/BillingService.java) có thể lập hóa đơn từ lượt khám, tính các khoản và cập nhật trạng thái dựa trên tổng tiền thu.
- [DispenseServiceImpl](Backend/src/main/java/com/hospital/hospitalmis/service/impl/DispenseServiceImpl.java) tạo phiếu, kiểm tra lượng tồn, trừ kho theo lô, ghi biến động và cập nhật trạng thái đơn.
- Đây là mô tả các chức năng liên quan. Chưa xác nhận hệ thống bắt buộc thanh toán trước khi cấp thuốc hoặc mọi bước đều chạy thành công trong một phiên.

<a id="sua"></a>
## 7. Những phần cần sửa và tiêu chí hoàn thành

**Cách đọc** · P0 cần xử lý trước khi dùng dữ liệu thật. P1 cần hoàn thiện để có bản demo ổn định, tái lập được. P2 giúp dễ bảo trì. Các đề xuất dưới đây chưa được áp dụng vào mã nguồn.

### P0 — Quyền truy cập, tài khoản và cấp phát thuốc

| Vị trí | Hiện trạng và thay đổi đề xuất | Kiểm tra sau khi sửa |
|---|---|---|
| [SecurityConfig](Backend/src/main/java/com/hospital/hospitalmis/security/SecurityConfig.java), [AuthController](Backend/src/main/java/com/hospital/hospitalmis/controller/AuthController.java) | Cấu hình cho phép toàn bộ nhóm `/api/auth/**`, trong đó có chức năng đăng ký nhân viên. Các nhóm khác chủ yếu yêu cầu đăng nhập. Thu hẹp danh sách công khai và kiểm tra vai trò theo hành động tại backend. | Kiểm thử tự động với tài khoản giả lập theo từng vai trò. Chỉ vai trò được giao quyền mới tạo được nhân viên hoặc thực hiện nghiệp vụ tương ứng. |
| [PatientPortalController](Backend/src/main/java/com/hospital/hospitalmis/controller/PatientPortalController.java), [EncounterDetailService](Backend/src/main/java/com/hospital/hospitalmis/service/EncounterDetailService.java) | Luồng xem chi tiết chưa thể hiện điều kiện sở hữu như khi lấy danh sách. Dùng mã bệnh nhân từ phiên xác thực để giới hạn truy vấn, đồng thời quy định riêng quyền xem của nhân viên. | Test với hai hồ sơ giả. Mỗi bệnh nhân chỉ nhận chi tiết thuộc mình. Kiểm tra cả danh sách và chi tiết. |
| [patientService.ts](Frontend/src/services/patientService.ts), [AuthService](Backend/src/main/java/com/hospital/hospitalmis/service/AuthService.java) | Màn hình lễ tân đang truyền mật khẩu mặc định dùng chung. Tách tạo hồ sơ và kích hoạt tài khoản. Dùng cơ chế đặt mật khẩu riêng. Đồng bộ kiểu phản hồi vì frontend khai báo `Patient` trong khi API đăng ký trả `LoginResponse`. | Tạo hồ sơ từ màn hình lễ tân, kiểm tra kiểu dữ liệu nhận lại và phiên nhân viên. Tài khoản mới không dùng chung mật khẩu. |
| [DispenseServiceImpl](Backend/src/main/java/com/hospital/hospitalmis/service/impl/DispenseServiceImpl.java), [DrugBatchRepository](Backend/src/main/java/com/hospital/hospitalmis/repository/DrugBatchRepository.java) | Có kiểm tra tồn kho nhưng cần đối chiếu đúng thuốc, lượng còn được cấp, hạn dùng và trạng thái đơn. Bảo vệ cả đơn và lô trong cùng giao dịch. Nếu cấp từng phần, chỉ hoàn tất đơn khi đã cấp đủ. | Test cấp từng phần, vượt đơn, sai thuốc, lô hết hạn và hai yêu cầu đồng thời. Khi từ chối, số tồn, phiếu và biến động kho phải giữ nguyên. |

**Dữ liệu cần đối soát** · Lần kiểm tra MySQL ngày 18/12/2026 ghi nhận 14 đơn, 15 phiếu cấp và 2 đơn có tổng lượng cấp hoàn tất vượt lượng kê theo từng thuốc. Chưa xác định được nguyên nhân hay đây có phải dữ liệu thử nghiệm. Đối chiếu phiếu, đơn và lịch sử kho trước khi quyết định điều chỉnh. Không tự động xóa phiếu.

### P1 — Tính đúng đắn và khả năng bàn giao

| Vị trí | Việc cần làm | Tiêu chí hoàn thành |
|---|---|---|
| [AppointmentServiceImpl](Backend/src/main/java/com/hospital/hospitalmis/service/impl/AppointmentServiceImpl.java) | Thống nhất yêu cầu về khoa và bác sĩ. Hàm tạo cho phép thiếu hai trường nhưng check-in sử dụng trực tiếp cả hai. Kiểm tra lại giờ trống khi lưu, chống check-in lặp và cấp số trùng theo khoa/ngày. | Dữ liệu thiếu được xử lý rõ ràng. Hai yêu cầu đồng thời không tạo lịch xung đột, hai lượt khám cho cùng lần tiếp nhận hoặc số chờ trùng. |
| [BillingService.addPayment](Backend/src/main/java/com/hospital/hospitalmis/service/BillingService.java) | Kiểm tra số tiền dương, số dư, trạng thái hóa đơn và giao dịch lặp trước khi ghi. Bảo vệ giao dịch đồng thời. | Thu một phần rồi thu đủ cho kết quả đúng. Gửi lại cùng giao dịch không tăng tiền. Khoản không hợp lệ không tạo bản ghi. |
| [Frontend](Frontend/src/) | Sửa 8 lỗi `TS6133` ở 6 file liệt kê dưới đây. Loại bỏ import thừa và xác định xem `onLogout` có cần gắn vào giao diện. | `npm.cmd run build` hoàn tất cả TypeScript và Vite. Kiểm tra đăng xuất vẫn hoạt động. |
| [Cấu hình backend](Backend/src/main/resources/application.properties), [axiosClient](Frontend/src/api/axiosClient.ts) | Đưa thông tin kết nối và bí mật sang biến môi trường. Cấu hình URL API và CORS theo môi trường. Chuẩn bị migration schema cùng dữ liệu mẫu giả. | Khởi tạo được trên MySQL trống dành riêng cho test, chạy được từ bản clone mới, không cần chép dữ liệu thật. |
| [Kiểm thử backend](Backend/src/test/java/com/hospital/hospitalmis/HospitalMisApplicationTests.java) | Bài test hiện có chỉ khởi tạo Spring context. Thêm test nghiệp vụ P0 và P1, cấu hình database test riêng. | Test độc lập dữ liệu trên máy cá nhân, có cả trường hợp thành công, bị từ chối và rollback khi lỗi. |

**Các file gây lỗi build ở lần kiểm tra ngày 18/12/2026**

| File | Khai báo chưa sử dụng |
|---|---|
| [VitalSignsCard.tsx](Frontend/src/components/medicalExam/VitalSignsCard.tsx) | `React` |
| [ProtectedRouter.tsx](Frontend/src/components/ProtectedRouter.tsx) | `React` |
| [Sidebar.tsx](Frontend/src/components/Sidebar.tsx) | `React` |
| [MainLayoutV2.tsx](Frontend/src/layout/MainLayoutV2.tsx) | `onLogout` |
| [PortalHistory.tsx](Frontend/src/pages/portal/PortalHistory.tsx) | `React`, `Calendar` |
| [PortalHistoryDetail.tsx](Frontend/src/pages/portal/PortalHistoryDetail.tsx) | `React`, `User` |

### P2 — Giảm mã trùng và chi phí bảo trì

- Gộp các lời gọi bệnh nhân sau khi đối chiếu mục đích tạo hồ sơ và đăng ký tài khoản. Chuyển kiểu dùng chung sang `types`. Kiểm tra các modal nhập kiểu từ file cũ trước khi xóa.
- Thống nhất tên route kho `/inventorys` với menu và liên kết nội bộ. Nếu đổi URL, giữ chuyển hướng cho đường dẫn cũ.
- Tách phần tính giá, bảo hiểm và ghi nhận thanh toán trong `BillingService` sau khi có test bảo vệ cách tính hiện tại. Dọn mã đã chú thích trong `AuthService`.
- Bổ sung README với phiên bản công cụ, cách tạo database mẫu, lệnh chạy và tài khoản thử theo vai trò. Thêm kiểm tra build và test tự động cho mỗi thay đổi.

<a id="kiem-tra"></a>
## 8. Cách chạy và kiểm tra sau khi sửa

Mở hai cửa sổ PowerShell tại thư mục gốc. Máy hiện tại đã có MySQL và thư viện frontend. Với bản clone mới, cần chuẩn bị database trước và chạy `npm.cmd ci` trong Frontend để cài thư viện theo lockfile.

**Cửa sổ 1 · Backend**

```powershell
Set-Location .\Backend
.\mvnw.cmd spring-boot:run
```

**Cửa sổ 2 · Frontend**

```powershell
Set-Location .\Frontend
npm.cmd run dev -- --port 5173 --strictPort
```

Mở [trang đăng nhập](http://localhost:5173/login). Giữ đúng địa chỉ `http://localhost:5173` vì CORS hiện cho phép origin này. Dừng mỗi tiến trình bằng `Ctrl+C`.

**Kiểm tra độc lập từ thư mục gốc**

```powershell
Push-Location .\Backend
.\mvnw.cmd test
Pop-Location

Push-Location .\Frontend
npm.cmd run build
Pop-Location
```

| Hạng mục | Kết quả đã ghi nhận ngày 18/12/2026 | Giới hạn |
|---|---|---|
| Spring Boot và MySQL | Khởi động được, truy vấn được 35 bảng | Chưa xác nhận mọi nghiệp vụ |
| Giao diện | Trang `/login` trả HTTP 200 ở chế độ dev | Chưa xác nhận đăng nhập theo từng vai trò |
| Maven Test | 1 bài `contextLoads` đạt | Chưa kiểm tra logic khám, kho và thanh toán |
| Frontend build | 8 lỗi TypeScript | Chưa tạo được bản build hoàn chỉnh |

**Kịch bản nghiệm thu đề xuất** · Trên database thử nghiệm, dùng hồ sơ giả từ đặt lịch → tiếp nhận → khám → chỉ định và trả kết quả → kê đơn → lập hóa đơn → thu tiền → cấp thuốc → xem lịch sử. Sau từng bước, đối chiếu trạng thái trên giao diện với dữ liệu đã lưu. Kết thúc bằng việc kiểm tra số lượng đã cấp, tồn kho, số tiền thu và quyền xem hồ sơ theo mục 7.
