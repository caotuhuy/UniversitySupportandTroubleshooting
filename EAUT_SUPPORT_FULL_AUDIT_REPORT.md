# BÁO CÁO KIỂM TOÁN TOÀN DIỆN MÃ NGUỒN (FULL SOURCE CODE AUDIT)
**Dự án:** EAUT SUPPORT – Hệ thống quản lý yêu cầu hỗ trợ và xử lý sự cố trong trường đại học  
**Ngày kiểm toán:** 25/11/2026  
**Phạm vi:** Toàn bộ mã nguồn Backend Java, Frontend (Thymeleaf/JS/CSS), Cấu hình, Database Schema (`csdl.text`) và Test (`src/test`).  
**Trạng thái:** Chỉ đọc & đánh giá (không chỉnh sửa bất kỳ file nào).

---

## PHẦN I. TỔNG QUAN DỰ ÁN

### 1. Kiến trúc & Công nghệ hiện tại
- **Kiến trúc:** Layered Architecture (`Controller / API Controller` → `Service / ServiceImpl` → `Repository` → `Entity` / `MySQL`).
- **Nền tảng:** Java 21 (`21.0.11`), Spring Boot `3.3.4`, Spring Security, Spring Data JPA / Hibernate `6.5.3.Final`, Thymeleaf + `thymeleaf-extras-springsecurity6`, Bean Validation (`spring-boot-starter-validation`), MySQL Connector/J (`8.3.0`), Maven (`3.9.16`).
- **Cơ chế xác thực:** Form Login stateful với session cookie (`JSESSIONID`), `BCryptPasswordEncoder`, `CustomUserDetailsService`.

### 2. Thống kê cấu trúc package & số lượng file

| Thành phần / Package | Số lượng file | Chi tiết |
| :--- | :---: | :--- |
| `pom.xml` & `application.properties` | 2 | Cấu hình Maven và kết nối MySQL (`qlhotrotruonghoc`) |
| `com.donga.qlhotro` (Root) | 1 | `QlHoTroApplication.java` |
| `com.donga.qlhotro.api` | 14 | `Auth`, `Category`, `Dashboard`, `Device`, `Feedback`, `Notification`, `RequestAttachment`, `RequestHistory`, `Room`, `SlaConfig`, `SupportRequest`, `TechnicianRequest`, `Test`, `User` |
| `com.donga.qlhotro.controller` | 1 | `HomeController.java` (18 route mapping) |
| `com.donga.qlhotro.config` | 4 | `SecurityConfig`, `WebMvcConfig`, `CurrentUriInterceptor`, `DataInitializer` |
| `com.donga.qlhotro.security` | 3 | `CustomUserDetails`, `CustomUserDetailsService`, `SecurityUtils` |
| `com.donga.qlhotro.entity` | 12 (+1 `package-info`) | Ánh xạ 12 bảng + 1 bảng trung gian `user_roles` = 13 bảng |
| `com.donga.qlhotro.enums` | 8 (+1 `package-info`) | `CategoryStatus`, `DeviceStatus`, `Priority`, `RequestStatus`, `RoleName`, `RoomStatus`, `SlaStatus`, `UserStatus` |
| `com.donga.qlhotro.dto` | 23 (+1 `package-info`) | Các Request/Response DTO + `ApiResponse<T>` |
| `com.donga.qlhotro.exception` | 3 (+1 `package-info`) | `GlobalExceptionHandler`, `ResourceNotFoundException`, `InvalidStatusTransitionException` |
| `com.donga.qlhotro.repository` | 12 (+1 `package-info`) | 12 `JpaRepository` tương ứng 12 Entity |
| `com.donga.qlhotro.service` | 13 (+1 `package-info`) | 13 Service interfaces |
| `com.donga.qlhotro.service.impl` | 13 | 13 Service implementations |
| `src/main/resources/templates` | 18 | 17 trang HTML + `fragments/layout.html` |
| `src/main/resources/static/js` | 16 | JS tương tác REST API theo từng trang |
| `src/main/resources/static/css` | 14 | Design System, Layout & CSS theo trang |
| `src/test/java` | 1 | `SupportRequestWorkflowTest.java` (4 unit tests giả lập) |

### 3. Kết quả Build & Test
- `mvn -version`: Apache Maven 3.9.16, Java 21.0.11.
- `mvn test`: Chạy `SupportRequestWorkflowTest` — **4 tests, 0 failures, 0 errors, 0 skipped** (`BUILD SUCCESS`). Tuy nhiên, 4 test này chỉ kiểm tra setter/getter DTO và phép so sánh `LocalDateTime` cục bộ, **không khởi tạo Spring Context và không gọi bất kỳ Service/Repository nào**.
- `mvn -q -DskipTests package`: Thành công (`exit code 0`).
- **Kiểm thử trình duyệt thực tế:** Chưa xác minh được trên Chrome vì Chrome chưa bật remote debugging và tài khoản trong DB `qlhotrotruonghoc` khác mật khẩu seed mặc định.

---

## PHẦN II. KIỂM KÊ CHỨC NĂNG

| STT | Vai trò | Module | Chức năng | Giao diện | Backend | Database | Security | Test | Kết luận |
| :-: | :--- | :--- | :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| 1 | ALL | Auth | Đăng nhập, đăng xuất | Có (`login.html`, `layout.html`) | Có (`SecurityConfig`) | Có (`users`) | Có (FormLogin, BCrypt; **tắt CSRF**) | Chưa | CẦN NÂNG CẤP |
| 2 | ALL | Profile | Quản lý hồ sơ cá nhân | Có (`profile.html`) | Có (`AuthApiController`) | Có (`users`) | Có (theo session) | Chưa | HOÀN THIỆN |
| 3 | ALL | Profile | Đổi mật khẩu | Có (`profile.html`) | Có (`AuthApiController`) | Có (`users`) | Có (kiểm tra old pass) | Chưa | HOÀN THIỆN |
| 4 | ALL | Notification | Xem thông báo & đánh dấu đã đọc | Có (`notifications.html`) | Có (`NotificationApiController`) | Có (`notifications`) | Có ở Controller; **thiếu ở Service** | Chưa | CẦN NÂNG CẤP |
| 5 | STUDENT | Dashboard | Dashboard & thống kê cá nhân | Có (`dashboard.html`) | Có (`DashboardServiceImpl`) | Có (`support_requests`) | Có (lọc theo `requesterId`) | Chưa | HOÀN THIỆN |
| 6 | STUDENT | Request | Tạo yêu cầu hỗ trợ | Có (`create-request.html`) | Có (`SupportRequestApiController`) | Có (`support_requests`) | Có (ép `requesterId` theo user) | Chưa | CẦN NÂNG CẤP |
| 7 | STUDENT | Request | Xem danh sách, tìm kiếm, lọc trạng thái/ưu tiên | Có (`requests.html`) | Có (`SupportRequestApiController`) | Có (`support_requests`) | Có (lọc `requesterId`) | Chưa | CẦN NÂNG CẤP |
| 8 | STUDENT | Request | Chỉnh sửa yêu cầu | Có (`request-edit.html`) | Có (`SupportRequestApiController`) | Có (`support_requests`) | **Lỏng với role TECHNICIAN** | Chưa | ĐANG LỖI |
| 9 | STUDENT | Request | Xem chi tiết & lịch sử xử lý | Có (`request-detail.html`) | Có (`SupportRequest` + `History`) | Có (`request_history`) | Có (chỉ xem của mình) | Chưa | HOÀN THIỆN |
| 10 | STUDENT | Request | Hủy yêu cầu | Có (`request-detail.html`) | Có (`cancelRequest`) | Có (`support_requests`) | **Lỏng với role TECHNICIAN** | Chưa | ĐANG LỖI |
| 11 | STUDENT | Attachment | Upload & Download tệp đính kèm | Có (`create-request`, `detail`) | Có (`RequestAttachmentApiController`) | Có (`request_attachments`) | **Lỗ hổng IDOR `attachmentId`** | Chưa | ĐANG LỖI |
| 12 | STUDENT | Request | Phản hồi bổ sung thông tin (`WAITING_INFO` → `IN_PROGRESS`) | Có (`request-detail.html`) | Có (`resumeRequest`) | Có (`support_requests`) | Có cho Student; **lỏng với Tech** | Chưa | CẦN NÂNG CẤP |
| 13 | STUDENT | Feedback | Đánh giá sau khi hoàn thành | Có (`request-detail.html`) | Có (`FeedbackApiController`) | Có (`feedbacks`) | Có ở `POST`; **thiếu check ở `GET`** | Chưa | CẦN NÂNG CẤP |
| 14 | TECHNICIAN | Dashboard | Dashboard kỹ thuật viên & hiệu suất | Có (`dashboard.html`) | Có (`DashboardServiceImpl`) | Có (`request_assignments`) | Có; **đếm cả assignment đã chuyển giao** | Chưa | ĐANG LỖI |
| 15 | TECHNICIAN | Workflow | Danh sách & lọc công việc được phân công | Có (`technician-requests.html`) | Có (`TechnicianRequestApiController`) | Có (`request_assignments`) | Có; **lẫn ticket đã chuyển cho người khác** | Chưa | ĐANG LỖI |
| 16 | TECHNICIAN | Workflow | Tiếp nhận (`accept`), cập nhật tiến độ, yêu cầu thêm thông tin, hoàn thành | Có (`technician-requests.html`, `request-detail.html`) | Có (`SupportRequestServiceImpl`) | Có (`support_requests`, `request_assignments`) | **KTV cũ vẫn thao tác được sau reassign** | Chưa | ĐANG LỖI |
| 17 | ADMIN | Dashboard | Thống kê tổng quan, trạng thái, danh mục, KTV, SLA | Có (`dashboard.html`) | Có (`DashboardServiceImpl`) | Có (`support_requests`, `sla_configs`) | Có | Chưa | CẦN NÂNG CẤP |
| 18 | ADMIN | Dashboard | Thống kê theo thời gian & thời gian xử lý TB | Chưa có | Chưa có | Có cột `created_at`, `completed_at` | — | — | CHƯA CÓ |
| 19 | ADMIN | Dispatch | Tiếp nhận, từ chối, phân công, tái phân công | Có (`admin-requests.html`) | Có (`SupportRequestApiController`) | Có (`request_assignments`) | Có (`@PreAuthorize('ADMIN')`) | Chưa | CẦN NÂNG CẤP |
| 20 | ADMIN | Users | Quản lý tài khoản (Thêm, Sửa, Khóa, Mở khóa) | Có (`admin-users.html`) | Có (`UserApiController`) | Có (`users`) | Có (`/api/users/**` ADMIN) | Chưa | CẦN NÂNG CẤP |
| 21 | ADMIN | Roles | Quản lý vai trò riêng biệt | Chưa có | Chỉ có `RoleService` (không có API) | Có (`roles`, `user_roles`) | — | Chưa | CHƯA HOÀN THIỆN |
| 22 | ADMIN | Technician | Trang quản lý kỹ thuật viên riêng | Chưa có (gộp trong `admin-users`) | Chưa có API lọc KTV chuyên biệt | Có (`users` + `roles`) | — | Chưa | CHƯA HOÀN THIỆN |
| 23 | ADMIN | Categories | Quản lý danh mục sự cố | Có (`admin-categories.html`) | Có (`CategoryApiController`) | Có (`categories`) | Có | Chưa | HOÀN THIỆN |
| 24 | ADMIN | Rooms | Quản lý phòng học | Có (`admin-rooms.html`) | Có (`RoomApiController`) | Có (`rooms`) | **Lỗi enum `MAINTENANCE` ở UI** | Chưa | ĐANG LỖI |
| 25 | ADMIN | Devices | Quản lý thiết bị | Có (`admin-devices.html`) | Có (`DeviceApiController`) | Có (`devices`) | **Lỗi enum `ACTIVE`/`INACTIVE` & thiếu `deviceType` ở UI** | Chưa | ĐANG LỖI |
| 26 | ADMIN | SLA | Quản lý cấu hình SLA | Có (`admin-sla.html`) | Có (`SlaConfigApiController`) | Có (`sla_configs`) | Có (`/api/sla/**` ADMIN) | Chưa | HOÀN THIỆN |
| 27 | ADMIN | Feedback | Quản lý phản hồi & đánh giá | Có (`admin-feedbacks.html`) | Có (`FeedbackApiController`) | Có (`feedbacks`) | Có (`@PreAuthorize('ADMIN')`) | Chưa | HOÀN THIỆN |
| 28 | ADMIN | Notification | Quản lý / gửi thông báo hệ thống | Chưa có UI gửi | Có `POST /api/notifications` | Có (`notifications`) | Có (`@PreAuthorize('ADMIN')`) | Chưa | CHƯA HOÀN THIỆN |
| 29 | ADMIN | Report | Xuất Excel | Chưa có | Chưa có (thiếu Apache POI) | — | — | — | CHƯA CÓ |
| 30 | ADMIN | Report | Xuất PDF | Chưa có | Chưa có (thiếu iText/OpenPDF) | — | — | — | CHƯA CÓ |

---

## PHẦN III. DANH SÁCH CHỨC NĂNG CÒN THIẾU

### 1. STUDENT
- Chức năng đánh dấu **đã đọc tất cả** thông báo ở Backend (hiện `notifications.js` phải gọi vòng lặp từng API `PUT /api/notifications/{id}/read`).
- Chức năng lọc/tìm kiếm phía server kết hợp nhiều tiêu chí (danh mục + trạng thái + khoảng thời gian).

### 2. TECHNICIAN
- Bảng thống kê hiệu suất cá nhân chuyên sâu (thời gian xử lý trung bình, tỷ lệ đúng hạn SLA của riêng kỹ thuật viên).
- Chức năng xem danh sách công việc đang bị cảnh báo sắp quá hạn SLA trực tiếp trên màn hình nhiệm vụ.

### 3. ADMIN
- **Xuất báo cáo Excel & PDF** (chưa có thư viện trong `pom.xml`, chưa có API và giao diện).
- **Thống kê theo thời gian** (theo ngày/tháng/tuần) và **thống kê thời gian xử lý trung bình** (`DashboardStatisticsDTO` chưa có trường này).
- **API & UI quản lý vai trò** (`RoleApiController` chưa tồn tại dù có `RoleService`).
- **Giao diện gửi thông báo hệ thống** (`POST /api/notifications` đã có ở Backend nhưng Admin chưa có UI để gửi).
- **Màn hình quản lý kỹ thuật viên chuyên biệt** (theo dõi khối lượng công việc đang mở của từng KTV).

### 4. SYSTEM
- **Job tự động (`@Scheduled`) cảnh báo SLA & phát hiện quá hạn:** Hiện chưa có bất kỳ `@Scheduled` task nào; hệ thống chỉ tính trạng thái quá hạn khi người dùng mở API xem danh sách/dashboard.
- **Phân trang phía Server (`Pageable`):** Tất cả API danh sách hiện tại trả về `List<...>` toàn bộ bảng; chỉ có 3 trang request phân trang bằng JS ở client.
- **Kiểm thử tự động thực chất:** Chưa có unit test cho Service (MockMvc / Mockito) hoặc integration test cho Security & Workflow.

---

## PHẦN IV. DANH SÁCH LỖI

### Lỗi 1 (Nghiêm trọng — Bảo mật / IDOR): Tải và xóa tệp đính kèm chéo giữa các yêu cầu khác nhau
- **Mức độ nghiêm trọng:** **Cao (Critical / P0)**
- **File liên quan:** `src/main/java/com/donga/qlhotro/api/RequestAttachmentApiController.java`
- **Vị trí:** `downloadAttachment()` (dòng 90–110) và `deleteAttachment()` (dòng 112–121).
- **Nguyên nhân:** Controller gọi `checkRequestAccess(requestId, currentUser)` để kiểm tra quyền trên `requestId`, nhưng sau đó lại lấy `attachmentService.getAttachmentEntity(attachmentId)` mà **không kiểm tra `attachment.getRequest().getId().equals(requestId)`**.
- **Ảnh hưởng:** Sinh viên sở hữu Request A có thể truyền `requestId=A` và `attachmentId=B` (của sinh viên khác) để tải hoặc xóa tệp đính kèm của Request B.
- **Hướng khắc phục đề xuất:** Bổ sung kiểm tra `if (!attachment.getRequest().getId().equals(requestId)) throw new ResourceNotFoundException(...)` hoặc `AccessDeniedException` trước khi tải/xóa.

### Lỗi 2 (Nghiêm trọng — Nghiệp vụ / Phân quyền): Kỹ thuật viên cũ vẫn giữ quyền truy cập & xử lý sau khi Tái phân công (`reassignRequest`)
- **Mức độ nghiêm trọng:** **Cao (High / P0)**
- **File liên quan:** `SupportRequestServiceImpl.java`, `RequestAssignmentServiceImpl.java`, `RequestAttachmentApiController.java`, `DashboardServiceImpl.java`
- **Vị trí:** `checkTechnicianAssignment()` (`SupportRequestServiceImpl.java:867-877`), `getAllRequests()` (`SupportRequestServiceImpl.java:94-103`), `checkRequestAccess()` (`RequestAttachmentApiController.java:59-61`).
- **Nguyên nhân:** Khi Admin gọi `reassignRequest()`, hệ thống đóng bản ghi cũ bằng cách gán `old.setCompletedAt(LocalDateTime.now())` và tạo bản ghi mới. Tuy nhiên, `checkTechnicianAssignment()` và các hàm truy vấn chỉ kiểm tra `anyMatch(a -> a.getTechnician().getId().equals(technicianId))` mà **không lọc `a.getCompletedAt() == null` (hoặc bản ghi mới nhất)**.
- **Ảnh hưởng:** Kỹ thuật viên cũ vẫn xem được chi tiết, tải file đính kèm, cập nhật tiến độ, yêu cầu thêm thông tin hoặc hoàn thành yêu cầu đã bị chuyển giao cho người khác; đồng thời Dashboard KTV và danh sách nhiệm vụ vẫn đếm cả yêu cầu đã chuyển đi.
- **Hướng khắc phục đề xuất:** Chỉ công nhận phân công hiện hành là bản ghi mới nhất hoặc có `completedAt == null` (khi trạng thái chưa kết thúc).

### Lỗi 3 (Nghiêm trọng — Bảo mật / Phân quyền): Kỹ thuật viên có thể sửa, hủy hoặc resume yêu cầu không thuộc quyền
- **Mức độ nghiêm trọng:** **Cao (High / P0)**
- **File liên quan:** `SupportRequestServiceImpl.java`
- **Vị trí:** `updateRequest()` (dòng 191), `cancelRequest()` (dòng 447), `resumeRequest()` (dòng 747).
- **Nguyên nhân:** Điều kiện kiểm tra ownership viết là `if (SecurityUtils.isStudent() && !SecurityUtils.isAdmin())` — bỏ sót vai trò `TECHNICIAN`.
- **Ảnh hưởng:** Một tài khoản có role `ROLE_TECHNICIAN` có thể gọi `PUT /api/requests/{id}`, `POST /api/requests/{id}/cancel`, hoặc `POST /api/requests/{id}/resume` trên bất kỳ yêu cầu nào (kể cả không được phân công).
- **Hướng khắc phục đề xuất:** Chặn rõ theo từng vai trò: `updateRequest` chỉ cho `ADMIN` hoặc `requester` (khi còn `PENDING`/`WAITING_INFO`); `cancelRequest` chỉ cho `ADMIN` hoặc `requester`; `resumeRequest` chỉ cho `ADMIN`, `requester` hoặc `technician` đang phụ trách.

### Lỗi 4 (Nghiêm trọng — Bảo mật): Tắt CSRF toàn cục trên ứng dụng dùng Session Cookie
- **Mức độ nghiêm trọng:** **Cao (High / P0)**
- **File liên quan:** `src/main/java/com/donga/qlhotro/config/SecurityConfig.java`
- **Vị trí:** Dòng 51 (`.csrf(csrf -> csrf.disable())`).
- **Nguyên nhân:** Tắt hoàn toàn CSRF trong khi xác thực dựa trên cookie `JSESSIONID`.
- **Ảnh hưởng:** Dễ bị tấn công Cross-Site Request Forgery (CSRF) nếu người dùng đang đăng nhập truy cập trang độc hại.
- **Hướng khắc phục đề xuất:** Bật CSRF mặc định hoặc dùng `CookieCsrfTokenRepository` và gửi token `X-XSRF-TOKEN` từ Frontend `fetch()`.

### Lỗi 5 (Chức năng — Frontend/Backend lệch Enum): Trang Quản lý Thiết bị và Phòng gửi giá trị Enum không tồn tại
- **Mức độ nghiêm trọng:** **Cao (High / P1)**
- **File liên quan:** `admin-devices.html`, `admin-devices.js`, `admin-rooms.html`, `admin-rooms.js`
- **Vị trí:** `admin-devices.html` dòng 33, 36, 108, 111 (`ACTIVE`, `INACTIVE`); `admin-devices.js` dòng 99; `admin-rooms.html` dòng 100 (`MAINTENANCE`).
- **Nguyên nhân:** `DeviceStatus` enum là `{GOOD, BROKEN, MAINTENANCE, DISPOSED}`, `RoomStatus` enum là `{ACTIVE, INACTIVE}`, nhưng HTML/JS lại dùng giá trị sai (`ACTIVE`/`INACTIVE` cho thiết bị, `MAINTENANCE` cho phòng).
- **Ảnh hưởng:** Thao tác thêm/sửa thiết bị trạng thái "Hoạt động"/"Ngừng dùng" hoặc phòng "Bảo trì" sẽ bị Backend từ chối lỗi deserialize JSON (`500 Internal Server Error` do chưa bắt `HttpMessageNotReadableException`).
- **Hướng khắc phục đề xuất:** Đồng bộ option trong HTML và mapping trong JS theo đúng `DeviceStatus` và `RoomStatus`.

### Lỗi 6 (Trung bình — Dữ liệu): Sinh mã `requestCode` có nguy cơ trùng lặp
- **Mức độ nghiêm trọng:** **Trung bình (Medium / P1)**
- **File liên quan:** `SupportRequestServiceImpl.java`
- **Vị trí:** Dòng 153 (`"REQ-" + System.currentTimeMillis() % 1000000`).
- **Nguyên nhân:** Lấy phần dư 6 chữ số của millisecond (lặp lại sau ~16,6 phút) trên cột `request_code` có ràng buộc `UNIQUE`.
- **Ảnh hưởng:** Có thể gây lỗi `DataIntegrityViolationException` (500) khi tạo yêu cầu.
- **Hướng khắc phục đề xuất:** Dùng format theo ngày + chuỗi ngẫu nhiên/sequence (ví dụ `REQ-yyyyMMdd-XXXX`).

### Lỗi 7 (Trung bình — Phân quyền API): Rò rỉ thông tin Feedback và thiếu kiểm tra quyền ở Service
- **Mức độ nghiêm trọng:** **Trung bình (Medium / P1)**
- **File liên quan:** `FeedbackApiController.java`, `NotificationServiceImpl.java`
- **Vị trí:** `FeedbackApiController.getFeedbackByRequest()` (dòng 64), `FeedbackApiController.getFeedbackByUser()` (dòng 78-83), `NotificationServiceImpl.markAsRead()` / `deleteNotification()`.
- **Nguyên nhân:** `GET /api/requests/{id}/feedback` không kiểm tra quyền truy cập request; `GET /api/feedbacks/user/{userId}` chỉ chặn `STUDENT` mà không chặn `TECHNICIAN`.
- **Ảnh hưởng:** Người dùng bất kỳ có thể xem đánh giá của yêu cầu người khác.
- **Hướng khắc phục đề xuất:** Kiểm tra `ADMIN` hoặc quyền sở hữu/phân công request tương tự `getRequestById()`.

### Lỗi 8 (Trung bình — Hiệu năng): Truy vấn N+1 nghiêm trọng trên danh sách yêu cầu
- **Mức độ nghiêm trọng:** **Trung bình (Medium / P2)**
- **File liên quan:** `SupportRequestRepository.java`, `SupportRequestServiceImpl.java`
- **Vị trí:** `mapToResponseDTO()` (dòng 917–1039).
- **Nguyên nhân:** Mỗi `SupportRequest` tải lazy `category`, `requester`, `room`, `device` và gọi thêm 2 query `findByRequestId` + `slaConfigRepository.findByPriority`.
- **Ảnh hưởng:** Với 100 yêu cầu, 1 lần gọi `GET /api/requests` phát sinh hàng trăm câu SQL.
- **Hướng khắc phục đề xuất:** Dùng `@EntityGraph` hoặc `JOIN FETCH` và cache/preload `SlaConfig` + `RequestAssignment`.

### Lỗi 9 (Thấp — Bảo mật / UX): Xử lý ngoại lệ chung lộ thông điệp nội bộ & thiếu handler cho lỗi ràng buộc/JSON
- **Mức độ nghiêm trọng:** **Thấp (Low / P2)**
- **File liên quan:** `GlobalExceptionHandler.java`, `SupportRequestApiController.java`
- **Vị trí:** `GlobalExceptionHandler.handleGlobalException()` (dòng 56–59); các endpoint dùng `Map<String, Object>` trong `SupportRequestApiController`.
- **Nguyên nhân:** Trả nguyên `ex.getMessage()` cho lỗi 500; thiếu handler cho `DataIntegrityViolationException`, `HttpMessageNotReadableException`, `MaxUploadSizeExceededException`.
- **Ảnh hưởng:** Người dùng nhận lỗi 500 khó hiểu khi xóa bản ghi đang có khóa ngoại (ví dụ xóa User đã tạo request) hoặc gửi sai định dạng enum.
- **Hướng khắc phục đề xuất:** Bổ sung `@ExceptionHandler` cụ thể và ẩn chi tiết lỗi hệ thống 500.

---

## PHẦN V. ĐÁNH GIÁ BACKEND

- **Entity:** Ánh xạ khớp với 13 bảng trong `csdl.text`. Sử dụng `FetchType.LAZY` hợp lý ở các quan hệ `@ManyToOne` (trừ `User.roles` dùng `EAGER` để phục vụ Spring Security). Thiếu `@UniqueConstraint(columnNames = {"request_id", "user_id"})` khai báo trên Entity `Feedback` (dù DB có `uq_feedback_request_user`).
- **DTO:** Tách biệt Request/Response DTO, có `@Valid` cho các CRUD chính. Tuy nhiên nhiều endpoint nghiệp vụ trong `SupportRequestApiController` và `NotificationApiController` vẫn nhận `Map<String, Object>` thay vì DTO có `@NotBlank`/`@NotNull`.
- **Repository:** Các interface kế thừa `JpaRepository` đơn giản, chưa có phân trang (`Page<T>`) và chưa có `@EntityGraph` / `JOIN FETCH`.
- **Service:** Đóng gói transaction (`@Transactional`) rõ ràng. Quy trình chuyển trạng thái có `validateTransition()` và `InvalidStatusTransitionException`, tự động ghi `RequestHistory` và gửi `Notification`. Tuy nhiên tồn tại các lỗ hổng kiểm tra quyền sau `reassign` và vai trò `TECHNICIAN` như đã nêu ở Phần IV.
- **Controller & API:**
  - Tổng cộng **14 API Controller** (gồm ~55+ endpoint) chuẩn hóa `ApiResponse<T>` (trừ `TestApiController` trả `Map` thô và `downloadAttachment` trả `Resource`).
  - `RoleService` tồn tại nhưng **không có `RoleApiController`** (không dùng ở API). `FeedbackService.updateFeedback()` tồn tại nhưng **không có endpoint gọi**.
  - **Không có API xuất Excel/PDF**, không có API thống kê theo khoảng thời gian.
- **Security:** `BCryptPasswordEncoder` + `CustomUserDetails` kiểm tra `LOCKED`/`ACTIVE` tốt. Điểm yếu lớn là `.csrf().disable()` và kiểm tra ownership ở Service chưa đồng nhất cho role `TECHNICIAN`.
- **Exception Handling:** Có `@RestControllerAdvice` nhưng thiếu xử lý `DataIntegrityViolationException`, `HttpMessageNotReadableException`, `MaxUploadSizeExceededException`.

---

## PHẦN VI. ĐÁNH GIÁ FRONTEND

- **Thymeleaf:** 17 trang + 1 fragment `layout.html` phân tách rõ, dùng `sec:authorize` ẩn/hiện menu và nút thao tác theo vai trò chính xác.
- **JavaScript:** Thuần Vanilla JS (`fetch`), tách module theo từng trang. Lưu ý:
  - Chưa xử lý CSRF token nếu sau này bật lại CSRF.
  - `admin-devices.js` và `admin-rooms.js` chứa trạng thái không khớp Enum Backend (Lỗi 5).
  - Một số ID tham chiếu trong JS (`requesterIdHidden`, `headerNotificationBadge`, `profileStatus`) là legacy không có trong HTML (có kiểm tra null nên không crash nhưng dư thừa).
  - Thiếu modal xác nhận thống nhất (nhiều chỗ dùng `window.confirm()` mặc định của trình duyệt).
- **CSS:** Đã được chuẩn hóa theo Design System v2.1 (`design-system.css`, `layout.css`), màu sắc Modern Enterprise SaaS đồng bộ, responsive tốt trên các breakpoint `1200px`, `1024px`, `768px`, `480px`.
- **Tương tác API:** Toàn bộ bảng phụ thuộc tải 1 lần toàn bộ danh sách từ API (`/api/requests`, `/api/users`, ...), chưa hỗ trợ phân trang server-side.

---

## PHẦN VII. ĐÁNH GIÁ DATABASE

Đối chiếu trực tiếp giữa 12 Entity JPA (+ `user_roles`) và 13 bảng trong [csdl.text](file:///d:/Bai_Tap_Lon/Cong_Nghe_Java/GitDesktop/UniversitySupportandTroubleshooting/csdl.text):

| STT | Bảng DB (`csdl.text`) | Entity JPA | Đối chiếu cấu trúc & Ràng buộc |
| :-: | :--- | :--- | :--- |
| 1 | `roles` | `Role` | Khớp (`id`, `name` UNIQUE, `description`) |
| 2 | `users` | `User` | Khớp (`username`, `email`, `student_code`, `employee_code` UNIQUE; `status` ENUM) |
| 3 | `user_roles` | `@ManyToMany` trên `User` | Khớp (`user_id`, `role_id` PK kép, `ON DELETE CASCADE`) |
| 4 | `categories` | `Category` | Khớp (`name` UNIQUE, `status` ENUM) |
| 5 | `rooms` | `Room` | Khớp (`room_code` UNIQUE, `status` ENUM `ACTIVE`/`INACTIVE`) |
| 6 | `devices` | `Device` | Khớp (`device_code` UNIQUE, `room_id` FK `SET NULL`, `status` ENUM `GOOD`/`BROKEN`/`MAINTENANCE`/`DISPOSED`) |
| 7 | `support_requests` | `SupportRequest` | Khớp (`request_code` UNIQUE, 4 FK, `priority` & `status` ENUM, 4 cột thời gian) |
| 8 | `request_attachments` | `RequestAttachment` | Khớp (`request_id` FK `CASCADE`, `uploaded_by` FK `RESTRICT`) |
| 9 | `request_assignments` | `RequestAssignment` | Khớp (`request_id` FK `CASCADE`, `technician_id` & `assigned_by` FK `RESTRICT`) |
| 10 | `request_history` | `RequestHistory` | Khớp (`request_id` FK `CASCADE`, `user_id` FK `RESTRICT`) |
| 11 | `notifications` | `Notification` | Khớp (`user_id` FK `CASCADE`, `is_read`) |
| 12 | `feedbacks` | `Feedback` | Khớp cột; Entity thiếu khai báo `@UniqueConstraint(request_id, user_id)` & `@Min(1)/@Max(5)` |
| 13 | `sla_configs` | `SlaConfig` | Khớp (`priority` UNIQUE, `response_time`, `resolution_time`, `warning_time`) |

### Vấn đề tiềm ẩn & Khả năng mở rộng (không đổi schema)
- **Thời điểm tiếp nhận (`RECEIVED`):** Bảng `support_requests` không có cột `received_at`, nhưng hoàn toàn có thể truy xuất từ `request_history` (`new_status = 'RECEIVED'`) mà không cần sửa schema.
- **Yêu cầu bị bỏ quên / chưa có KTV:** Có thể truy vấn trực tiếp các bản ghi `status IN ('PENDING', 'RECEIVED')` quá ngưỡng thời gian bằng `@Scheduled` mà không cần thêm bảng mới.
- **Xóa User/Category có ràng buộc `ON DELETE RESTRICT`:** Nếu không chặn mềm ở Service, xóa bản ghi đang có yêu cầu liên quan sẽ lỗi FK.

---

## PHẦN VIII. KẾ HOẠCH HOÀN THIỆN

| Giai đoạn | Module | Chức năng | File cần sửa/tạo | Công việc | Mức ưu tiên | Điều kiện nghiệm thu |
| :---: | :--- | :--- | :--- | :--- | :---: | :--- |
| 1 | Security / Attachment | Chống IDOR tải/xóa đính kèm | `RequestAttachmentApiController.java` | Kiểm tra `attachment.getRequest().getId().equals(requestId)` và assignment còn hiệu lực | **P0** | Không thể tải/xóa file của request khác; test 403/404 pass |
| 1 | Workflow / Auth | Khóa quyền KTV cũ sau Reassign & chặn sửa/hủy sai role | `SupportRequestServiceImpl.java` | Kiểm tra assignment hiện hành (`completedAt == null`), chặn `TECHNICIAN` gọi `updateRequest`/`cancelRequest` trái phép | **P0** | KTV cũ nhận 403 khi thao tác; KTV không sửa/hủy được ticket người khác |
| 1 | Security | Bật CSRF & bảo vệ Feedback GET | `SecurityConfig.java`, `FeedbackApiController.java`, JS | Bật `CookieCsrfTokenRepository` hoặc kiểm tra quyền xem feedback theo request | **P0** | Mọi request state-changing có CSRF hợp lệ; không lộ feedback chéo |
| 2 | UI / Enum | Sửa lệch Enum Device & Room | `admin-devices.html`, `admin-devices.js`, `admin-rooms.html`, `admin-rooms.js` | Đổi option về `GOOD/BROKEN/MAINTENANCE/DISPOSED` và `ACTIVE/INACTIVE`, thêm input `deviceType` bắt buộc | **P1** | Thêm/sửa thiết bị & phòng hoạt động 100% không lỗi 500 |
| 2 | Core / Exception | Chống trùng `requestCode` & bổ sung ExceptionHandler | `SupportRequestServiceImpl.java`, `GlobalExceptionHandler.java` | Sinh mã `REQ-yyyyMMdd-XXXX`; bắt lỗi `DataIntegrityViolationException`, `HttpMessageNotReadableException`, `MaxUploadSizeExceededException` | **P1** | Không còn lỗi 500 thô khi trùng mã, lỗi FK hoặc file quá lớn |
| 2 | Quality / Test | Viết Integration/Unit Test thật | `src/test/java/...` | Test `SupportRequestServiceImpl`, `SecurityConfig` phân quyền 3 role bằng MockMvc + H2/Testcontainers | **P1** | `mvn test` phủ các luồng chính & trường hợp lỗi chuyển trạng thái |
| 3 | Automation | Job cảnh báo SLA tự động | `QlHoTroApplication.java`, Service mới `SlaMonitorService` | Thêm `@EnableScheduling` + `@Scheduled` quét yêu cầu sắp hết/quá hạn SLA và tạo `Notification` | **P2** | Tự động sinh thông báo cảnh báo đúng ngưỡng `warning_time` |
| 3 | Performance | Tối ưu N+1 & Phân trang Server | `*Repository.java`, `SupportRequestServiceImpl.java` | Thêm `@EntityGraph` / `JOIN FETCH`, `Pageable`, API đánh dấu đã đọc tất cả thông báo | **P2** | Số query SQL giảm về O(1) mỗi trang; hỗ trợ phân trang API |
| 4 | Reporting | Thống kê theo thời gian & Xuất Excel/PDF | `pom.xml`, `DashboardServiceImpl.java`, `ReportApiController` | Thêm Apache POI & OpenPDF; bổ sung thống kê theo ngày/tháng, thời gian xử lý TB và nút Export | **P3** | Tải được file `.xlsx` và `.pdf` chuẩn font tiếng Việt |

---

## PHẦN IX. TỔNG KẾT

- **Tổng số hạng mục chức năng đã kiểm tra:** **30**
- **Số chức năng HOÀN THIỆN:** **7**
- **Số chức năng CẦN NÂNG CẤP:** **10**
- **Số chức năng CHƯA HOÀN THIỆN:** **3**
- **Số chức năng CHƯA CÓ:** **3**
- **Số chức năng ĐANG LỖI:** **7**
- **Số chức năng CHƯA XÁC MINH:** **0** *(về mặt mã nguồn đã đọc đủ; riêng kiểm thử tương tác trình duyệt thực tế được ghi nhận là chưa xác minh do môi trường Chrome remote debugging)*

### 10 công việc cần ưu tiên thực hiện đầu tiên
1. Sửa lỗ hổng IDOR trong `RequestAttachmentApiController` (kiểm tra `attachment.request.id == requestId`).
2. Sửa `checkTechnicianAssignment()` & `getAllRequests()` trong `SupportRequestServiceImpl` để thu hồi quyền KTV cũ sau `reassignRequest()`.
3. Siết kiểm tra quyền trong `updateRequest()`, `cancelRequest()`, `resumeRequest()` cho đúng 3 vai trò.
4. Đồng bộ enum `DeviceStatus` (`GOOD`, `DISPOSED`) và `RoomStatus` (`ACTIVE`, `INACTIVE`) ở `admin-devices` và `admin-rooms`.
5. Khắc phục sinh mã `requestCode` có nguy cơ trùng lặp trong `SupportRequestServiceImpl`.
6. Bổ sung kiểm tra quyền trên `GET /api/requests/{id}/feedback`, `GET /api/feedbacks/user/{userId}` và `NotificationServiceImpl`.
7. Bổ sung `@ExceptionHandler` cho `DataIntegrityViolationException`, `HttpMessageNotReadableException`, `MaxUploadSizeExceededException` trong `GlobalExceptionHandler`.
8. Bật lại bảo vệ CSRF (`CookieCsrfTokenRepository`) và đồng bộ header CSRF ở Frontend.
9. Tối ưu truy vấn N+1 trong `SupportRequestRepository` & `SupportRequestServiceImpl.mapToResponseDTO()`.
10. Viết bộ test tự động (`MockMvc` + Mockito) phủ toàn bộ quy trình 8 trạng thái và phân quyền 3 vai trò.
