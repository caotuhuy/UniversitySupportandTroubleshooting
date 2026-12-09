# BÁO CÁO HOÀN THIỆN TOÀN DIỆN DỰ ÁN EAUT SUPPORT
**Ngày hoàn thành:** 25/11/2026  
**Phạm vi:** Triển khai toàn bộ P0 (Bảo mật), P1 (Nghiệp vụ & Dữ liệu), P2 (Tối ưu & Tự động hóa SLA), P3 (Thống kê, Biểu đồ, Xuất Excel & PDF), Kiểm thử tự động & Build Maven.

---

## 1. Tổng quan
- **Tổng số hạng mục triển khai chính:** 16 hạng mục (5 hạng mục P0, 7 hạng mục P1, 3 hạng mục P2, 4 nhóm tính năng P3 + bộ kiểm thử tự động).
- **Tổng số lỗi đã khắc phục:** 9 nhóm lỗi từ báo cáo kiểm toán (IDOR tệp đính kèm, quyền KTV cũ sau tái phân công, lỗ hổng role KTV trên `update`/`cancel`/`resume`, tắt CSRF, rò rỉ quyền xem Feedback, lệch Enum `DeviceStatus` & `RoomStatus`, trùng lặp `requestCode`, thiếu Exception Handler & lộ message 500, truy vấn N+1 & sai số Dashboard KTV).
- **Tổng số chức năng mới bổ sung:** 8 chức năng (SLA Monitor `@Scheduled` chống trùng, Phân trang Server-side `/api/requests/paged`, API & UI Đánh dấu tất cả đã đọc + Admin gửi thông báo, `RoleApiController`, Trang Quản lý Kỹ thuật viên `/admin/technicians`, Trang Báo cáo & Thống kê `/admin/reports`, Xuất Excel `.xlsx` & PDF tiếng Việt, Biểu đồ xu hướng theo thời gian trên Dashboard).
- **Tổng số file Backend/Config/POM/Test tạo mới:** 8 file.
- **Tổng số file Frontend tạo mới:** 2 file (`admin-technicians.html`, `admin-reports.html`).
- **Tổng số file đã sửa trong đợt triển khai này:** 21 file (Java, POM, HTML, JS).

---

## 2. Khắc phục bảo mật (P0)
- **Chống IDOR tệp đính kèm (`RequestAttachmentApiController.java`):**
  - Bổ sung `getVerifiedAttachment(requestId, attachmentId)` xác minh `attachment.getRequest().getId().equals(requestId)` trong `downloadAttachment()` và `deleteAttachment()`. Nếu không khớp trả `404 ResourceNotFoundException`.
  - Sửa `checkRequestAccess()` chỉ công nhận kỹ thuật viên của phân công mới nhất (`findTopByRequestIdOrderByIdDesc`).
- **Thu hồi quyền kỹ thuật viên cũ sau tái phân công:**
  - Bổ sung `isCurrentTechnician()` trong `SupportRequestServiceImpl.java` dựa trên `findTopByRequestIdOrderByIdDesc(requestId)`.
  - Áp dụng nhất quán trên `getAllRequests()`, `getRequestById()`, `searchRequests()`, `filterByStatus()`, `filterByPriority()`, `checkTechnicianAssignment()`, `RequestAssignmentServiceImpl.getAssignmentsByTechnician()`, `DashboardServiceImpl` và `RequestAttachmentApiController`.
- **Siết chặt phân quyền `updateRequest()`, `cancelRequest()`, `resumeRequest()` (`SupportRequestServiceImpl.java`):**
  - `updateRequest()`: Chỉ `ADMIN` hoặc chính `requester` (khi trạng thái là `PENDING` hoặc `WAITING_INFO`). Chặn `TECHNICIAN` sửa nội dung yêu cầu gốc của sinh viên.
  - `cancelRequest()`: Chỉ `ADMIN` hoặc chính `requester`.
  - `resumeRequest()`: Chỉ `ADMIN`, `requester` hoặc `technician` đang phụ trách hiện hành.
- **Kích hoạt CSRF cho Spring Security 6 (`SecurityConfig.java` & `fragments/layout.html`):**
  - Cấu hình `CookieCsrfTokenRepository.withHttpOnlyFalse()` kết hợp `CsrfTokenRequestAttributeHandler` (`setCsrfRequestAttributeName(null)`).
  - Tích hợp interceptor cho `window.fetch` trong `fragments/layout.html` (`page-scripts`) tự động đính kèm header `X-XSRF-TOKEN` cho mọi request `POST`, `PUT`, `PATCH`, `DELETE`.
- **Phân quyền Feedback (`FeedbackServiceImpl.java`, `FeedbackApiController.java`):**
  - `getFeedbackByRequest()`: Chỉ `ADMIN`, `requester` của yêu cầu hoặc kỹ thuật viên đang phụ trách hiện hành.
  - `getFeedbackByUser()`: Chỉ `ADMIN` hoặc chính chủ `userId`.
  - `updateFeedback()`: Chỉ `ADMIN` hoặc người tạo đánh giá.

---

## 3. Hoàn thiện nghiệp vụ (P1)
- **Đồng bộ Enum Thiết bị & Phòng (`admin-devices.html`, `admin-devices.js`, `admin-rooms.html`):**
  - Đồng bộ `DeviceStatus` theo đúng `{GOOD, BROKEN, MAINTENANCE, DISPOSED}` và bắt buộc nhập `deviceType` trên form.
  - Loại bỏ tùy chọn `MAINTENANCE` không tồn tại trong `RoomStatus` (`{ACTIVE, INACTIVE}`).
- **Sinh mã `requestCode` an toàn (`SupportRequestServiceImpl.java`):**
  - Thay `System.currentTimeMillis() % 1000000` bằng `generateUniqueRequestCode()` định dạng `REQ-yyyyMMdd-XXXX` kèm kiểm tra `findByRequestCode()` và cơ chế retry/UUID fallback.
- **Global Exception Handler (`GlobalExceptionHandler.java`):**
  - Bổ sung xử lý `HttpMessageNotReadableException` (`400`), `DataIntegrityViolationException` (`409 Conflict`, không lộ SQL), `MaxUploadSizeExceededException` (`413`).
  - Ẩn chi tiết `ex.getMessage()` ở handler `500 Internal Server Error` và ghi log qua SLF4J.
- **Notification (`NotificationRepository`, `NotificationService`, `NotificationApiController`, `notifications.html`, `notifications.js`):**
  - Bổ sung `PUT /api/notifications/user/{userId}/read-all` và `PUT /api/notifications/read-all`.
  - Bổ sung kiểm tra ownership ở tầng Service (`markAsRead`, `markAllAsRead`, `deleteNotification`).
  - Bổ sung nút & modal **Gửi thông báo** cho `ADMIN` trên `notifications.html` (hỗ trợ gửi cá nhân hoặc gửi toàn bộ tài khoản `ACTIVE`).
- **Quản lý Vai trò & Bảo vệ Admin cuối cùng (`RoleApiController.java`, `UserServiceImpl.java`):**
  - Tạo `RoleApiController` (`GET /api/roles`, `GET /api/roles/{id}`, `@PreAuthorize("hasRole('ADMIN')")`).
  - Chặn khóa, xóa hoặc gỡ quyền của tài khoản `ROLE_ADMIN` hoạt động cuối cùng (`ensureNotLastActiveAdmin`).
- **Quản lý Kỹ thuật viên (`admin-technicians.html`, `HomeController.java`):**
  - Bổ sung trang `/admin/technicians` hiển thị danh sách kỹ thuật viên, tìm kiếm, lọc trạng thái và các chỉ số hiệu suất thực tế.

---

## 4. Tối ưu Backend (P2)
- **Khắc phục N+1 Query (`SupportRequestRepository.java`, `RequestAssignmentRepository.java`, `SupportRequestServiceImpl.java`):**
  - Bổ sung `@EntityGraph(attributePaths = {"category", "requester", "room", "device"})` trên các truy vấn của `SupportRequestRepository`.
  - Bổ sung `findByRequestIdIn()` với `@EntityGraph` và hàm `mapListToResponseDTOs()` preload đồng loạt `RequestAssignment` mới nhất và `SlaConfig` trước khi ánh xạ DTO.
- **Phân trang Server-side (`Pageable`):**
  - Bổ sung `GET /api/requests/paged` hỗ trợ `page`, `size` (giới hạn tối đa 100), `sortBy`, `sortDir`, `keyword`, `status`, `priority` theo đúng phạm vi quyền từng vai trò, giữ nguyên `GET /api/requests` để tương thích ngược Frontend.
- **Tối ưu Dashboard (`DashboardServiceImpl.java`):**
  - Dashboard Kỹ thuật viên chỉ tính các yêu cầu đang phụ trách hiện hành (`totalRequests` = số yêu cầu distinct hiện hành, `pendingRequests = 0`).
  - Thống kê `requestsByTechnician` của Admin chỉ tính phân công mới nhất của mỗi yêu cầu.

---

## 5. Tự động hóa SLA (P2)
- **Scheduler (`QlHoTroApplication.java`, `SlaMonitorService.java`):**
  - Bật `@EnableScheduling` và triển khai `SlaMonitorService.monitorSlaDeadlines()` chạy định kỳ (mặc định 5 phút, cấu hình qua `app.sla.monitor-interval-ms`).
  - Tự động phát hiện và gửi cảnh báo cho:
    1. Yêu cầu `PENDING`/`RECEIVED` quá `response_time` (`[SLA-UNASSIGNED]`).
    2. Yêu cầu sắp hết hạn trong ngưỡng `warning_time` (`[SLA-WARN]`).
    3. Yêu cầu quá hạn `resolution_time` (`[SLA-OVERDUE]`).
  - **Chống trùng lặp thông báo:** Kiểm tra `existsByUserIdAndTitleAndTypeAndCreatedAtAfter` trong cửa sổ 12 giờ trên bảng `notifications` hiện có (không cần tạo bảng mới). *Giới hạn kỹ thuật:* Trong môi trường chạy nhiều instance song song không có distributed lock, vẫn có khả năng race condition gửi trùng giữa các node.

---

## 6. Dashboard và Reporting (P3)
- **Thống kê theo thời gian & Hiệu suất KTV (`ReportService.java`, `ReportServiceImpl.java`, `ReportApiController.java`):**
  - `GET /api/reports/summary`: Lọc theo `fromDate`, `toDate`, `status`, `categoryId`, `priority`; tính `avgResolutionHours`, `completionRate`, `slaComplianceRate`, `requestsByDate`, và `technicianPerformances` (gồm `activeCount`, `completedCount`, `overdueCount`, `reassignedCount`, `avgResolutionHours`, `slaComplianceRate`).
  - `GET /api/reports/technicians/me`: Cho phép Kỹ thuật viên xem hiệu suất cá nhân.
- **Biểu đồ Dashboard (`dashboard.html`):**
  - Bổ sung biểu đồ cột **Yêu cầu theo thời gian** cho Admin kết nối dữ liệu thật từ `/api/reports/summary`.
- **Xuất Excel (`.xlsx`) & PDF (`.pdf`):**
  - Bổ sung `org.apache.poi:poi-ooxml:5.2.5` và `com.github.librepdf:openpdf:1.3.39` vào `pom.xml`.
  - `GET /api/reports/export/excel`: Xuất 2 sheet (`Danh sach yeu cau` và `Thong ke & Hieu suat`), tự động căn độ rộng cột.
  - `GET /api/reports/export/pdf`: Hỗ trợ font Unicode tiếng Việt (`arial.ttf` / `tahoma.ttf` / `segoeui.ttf` / `DejaVuSans.ttf`), bảng tổng hợp, hiệu suất KTV và chi tiết yêu cầu.
- **Giao diện Báo cáo (`admin-reports.html`):**
  - Bộ lọc ngày, trạng thái, ưu tiên, danh mục; xem trước KPI, biểu đồ theo ngày, bảng yêu cầu và 2 nút xuất Excel / PDF.

---

## 7. Frontend
- Bổ sung global CSRF header injection cho `fetch()` trong `fragments/layout.html`.
- Sửa lỗi lệch Enum trên `admin-devices.html`, `admin-devices.js`, `admin-rooms.html`.
- Hoàn thiện `notifications.html` & `notifications.js` (nút Đánh dấu tất cả đã đọc + modal Admin gửi thông báo).
- Thêm mới `admin-technicians.html` (`/admin/technicians`) và `admin-reports.html` (`/admin/reports`), cập nhật menu Sidebar tại `fragments/layout.html` và routing tại `HomeController.java`.
- Bổ sung biểu đồ xu hướng theo thời gian trên `dashboard.html`.

---

## 8. Database
Xác nhận giữ nguyên 100% cấu trúc 13 bảng ban đầu trong `qlhotrotruonghoc` (`csdl.text`):
- `roles`, `users`, `user_roles`, `categories`, `rooms`, `devices`, `support_requests`, `request_attachments`, `request_assignments`, `request_history`, `notifications`, `feedbacks`, `sla_configs`.
- **Không** thêm bảng, **không** xóa bảng, **không** đổi tên bảng/cột, **không** thay đổi kiểu dữ liệu hay quan hệ khóa chính/khóa ngoại.

---

## 9. Kiểm thử

| Hạng mục | Tổng số | Passed | Failed | Chưa xác minh |
|---|---:|---:|---:|---:|
| Unit Test (Workflow, Security Service, SLA, Report Export, Exception Handler) | 10 | 10 | 0 | 0 |
| Integration Test (Spring Context + MySQL thật) | 0 | 0 | 0 | Chưa chạy `@SpringBootTest` kết nối DB |
| Security Test (MockMvc IDOR, RBAC Service) | 2 | 2 | 0 | Chưa test E2E trên trình duyệt |
| Workflow Test (`SupportRequestWorkflowTest` + `SupportRequestSecurityServiceTest`) | 8 | 8 | 0 | 0 |
| API Test (MockMvc `RequestAttachmentApiController`) | 2 | 2 | 0 | Các endpoint khác mới kiểm tra qua biên dịch & Service |
| Frontend Test (Chrome UI E2E) | 0 | 0 | 0 | Chưa xác minh (Chrome remote debugging chưa bật) |
| Maven Build (`mvn clean test` & `mvn -q -DskipTests package`) | 2 | 2 | 0 | 0 |

*(Ghi chú: Tổng cộng 12/12 JUnit tests thuộc 4 test class chạy qua `mvn clean test` đều Pass: `SecurityAndControllerUnitTest` (2), `SlaAndReportServiceTest` (2), `SupportRequestSecurityServiceTest` (4), `SupportRequestWorkflowTest` (4). Đóng gói `target/qlhotro-0.0.1-SNAPSHOT.jar` thành công.)*

---

## 10. Danh sách file thay đổi

### File tạo mới
- `src/main/java/com/donga/qlhotro/api/RoleApiController.java` — API quản lý vai trò (`/api/roles`).
- `src/main/java/com/donga/qlhotro/api/ReportApiController.java` — API thống kê, hiệu suất KTV, xuất Excel & PDF (`/api/reports/**`).
- `src/main/java/com/donga/qlhotro/service/ReportService.java` — Interface dịch vụ báo cáo.
- `src/main/java/com/donga/qlhotro/service/impl/ReportServiceImpl.java` — Triển khai thống kê, Apache POI Excel & OpenPDF.
- `src/main/java/com/donga/qlhotro/service/impl/SlaMonitorService.java` — Job `@Scheduled` giám sát SLA & gửi thông báo chống trùng.
- `src/main/resources/templates/admin-technicians.html` — Giao diện quản lý & hiệu suất kỹ thuật viên.
- `src/main/resources/templates/admin-reports.html` — Giao diện báo cáo thống kê & xuất Excel/PDF.
- `src/test/java/com/donga/qlhotro/SupportRequestSecurityServiceTest.java` — Test bảo mật RBAC, reassign & workflow.
- `src/test/java/com/donga/qlhotro/SlaAndReportServiceTest.java` — Test SLA monitor deduplication & xuất Excel/PDF.
- `src/test/java/com/donga/qlhotro/SecurityAndControllerUnitTest.java` — Test MockMvc chống IDOR & GlobalExceptionHandler.

### File đã sửa (Backend, Config, POM & Frontend)
- `pom.xml` — Bổ sung `poi-ooxml` (`5.2.5`) và `openpdf` (`1.3.39`).
- `src/main/java/com/donga/qlhotro/QlHoTroApplication.java` — Bật `@EnableScheduling`.
- `src/main/java/com/donga/qlhotro/config/SecurityConfig.java` — Bật CSRF với `CookieCsrfTokenRepository`.
- `src/main/java/com/donga/qlhotro/controller/HomeController.java` — Thêm route `/admin/technicians`, `/admin/reports`.
- `src/main/java/com/donga/qlhotro/exception/GlobalExceptionHandler.java` — Bổ sung handler `400/409/413` và ẩn chi tiết lỗi 500.
- `src/main/java/com/donga/qlhotro/repository/SupportRequestRepository.java` — `@EntityGraph`, `findWithFilters`, `findByIdsWithFilters`, `findByStatusNotIn`.
- `src/main/java/com/donga/qlhotro/repository/RequestAssignmentRepository.java` — `@EntityGraph`, `findByRequestIdIn`, `findTopByRequestIdOrderByIdDesc`.
- `src/main/java/com/donga/qlhotro/repository/NotificationRepository.java` — `existsByUserIdAndTitleAndTypeAndCreatedAtAfter`.
- `src/main/java/com/donga/qlhotro/api/RequestAttachmentApiController.java` — Chống IDOR `attachmentId` và kiểm tra assignment mới nhất.
- `src/main/java/com/donga/qlhotro/api/SupportRequestApiController.java` — Thêm `GET /api/requests/paged`.
- `src/main/java/com/donga/qlhotro/api/FeedbackApiController.java` — Siết quyền `getFeedbackByUser`.
- `src/main/java/com/donga/qlhotro/api/NotificationApiController.java` — Thêm `read-all` và hỗ trợ gửi thông báo `ALL`.
- `src/main/java/com/donga/qlhotro/service/SupportRequestService.java` & `SupportRequestServiceImpl.java` — Thu hồi quyền KTV cũ, siết RBAC `update`/`cancel`/`resume`, `generateUniqueRequestCode()`, `mapListToResponseDTOs()`, `getRequestsPaged()`.
- `src/main/java/com/donga/qlhotro/service/impl/RequestAssignmentServiceImpl.java` — Lọc chỉ trả về phân công hiện hành của KTV.
- `src/main/java/com/donga/qlhotro/service/impl/FeedbackServiceImpl.java` — Kiểm tra quyền xem/sửa Feedback.
- `src/main/java/com/donga/qlhotro/service/NotificationService.java` & `NotificationServiceImpl.java` — `markAllAsRead()` & kiểm tra ownership.
- `src/main/java/com/donga/qlhotro/service/impl/DashboardServiceImpl.java` — Sửa thống kê KTV & Admin loại bỏ assignment đã chuyển giao.
- `src/main/resources/templates/fragments/layout.html` — Global CSRF `fetch()` interceptor & link Sidebar mới.
- `src/main/resources/templates/dashboard.html`, `notifications.html`, `admin-devices.html`, `admin-rooms.html` & `notifications.js`, `admin-devices.js` — Đồng bộ Enum, tính năng gửi/đọc tất cả thông báo, biểu đồ xu hướng.

---

## 11. Các vấn đề còn tồn tại & Giới hạn
- **Chưa kiểm thử End-to-End trên trình duyệt Chrome:** Do Chrome chưa bật remote debugging và tài khoản trong DB cục bộ khác mật khẩu seed, các tương tác UI thực tế (CSRF khi submit form/AJAX live, xuất Excel/PDF tải file trực tiếp qua trình duyệt, hiển thị responsive của 2 trang mới) cần được kiểm tra thêm khi khởi chạy lại server với bản JAR mới.
- **Phân trang trên bảng Admin phụ:** Các trang `admin-users`, `admin-devices`, `admin-rooms`, `admin-categories`, `admin-sla`, `admin-feedbacks` vẫn dùng API trả `List` toàn bộ; phân trang server-side (`Pageable`) mới triển khai cho `SupportRequest` (`/api/requests/paged`).
- **Chống trùng SLA Monitor đa node:** Cơ chế chống trùng thông báo dựa trên bảng `notifications` hiện tại phù hợp cho triển khai 1 instance (XAMPP/Tomcat đơn), chưa có distributed lock nếu scale nhiều instance.

---

## 12. Kết luận
**Trạng thái dự án: HOÀN THÀNH MỘT PHẦN (Sẵn sàng kiểm thử nghiệm thu thực tế trên trình duyệt).**  
Toàn bộ lỗi bảo mật P0, lỗi nghiệp vụ/enum P1, tối ưu hiệu năng & SLA tự động P2, thống kê/báo cáo Excel & PDF P3 đã được triển khai trực tiếp vào source code, giữ nguyên 100% schema 13 bảng Database và vượt qua **12/12 unit/MockMvc test** cùng **Maven package build**. Phần còn lại cần xác minh thực tế là chạy thử ứng dụng vừa build (`mvn spring-boot:run`) và kiểm tra các luồng E2E trên trình duyệt.
