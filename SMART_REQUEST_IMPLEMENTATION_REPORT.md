# BÁO CÁO TRIỂN KHAI MODULE SMART REQUEST — EAUT SUPPORT

## 1. Kiến trúc AI đã triển khai

Module **SMART REQUEST (Hybrid Smart Assignment)** được thiết kế theo kiến trúc phân lớp tách biệt rõ giữa tầng tích hợp AI bên ngoài và tầng nghiệp vụ Spring Boot:

- **Tầng cấu hình (`SmartAiProperties`)**: Đọc cấu hình linh hoạt qua biến môi trường (`SMART_AI_ENABLED`, `SMART_AI_PROVIDER`, `SMART_AI_ENDPOINT`, `SMART_AI_MODEL`, `SMART_AI_API_KEY`, `SMART_AI_TIMEOUT_MS`, `SMART_AI_CONFIDENCE_THRESHOLD`, `SMART_AI_MAX_ACTIVE_WORKLOAD`). Không lưu API key cứng trong mã nguồn.
- **Tầng tích hợp AI (`AiIntegrationService` / `AiIntegrationServiceImpl`)**: Giao tiếp trực tiếp với API mô hình AI thực tế (hỗ trợ **Google Gemini** và **OpenAI-compatible** API) thông qua `java.net.http.HttpClient` với `connectTimeout` và `requestTimeout` rõ ràng. AI chỉ trả về JSON có cấu trúc; Spring Boot thực hiện parse, loại bỏ markdown fence nếu có, kiểm tra tính hợp lệ của `summary`, `confidence`, đối chiếu `suggestedCategory` với danh mục `ACTIVE` trong database và `suggestedPriority` với enum `Priority`.
- **Tầng chấm điểm kỹ thuật viên (`TechnicianScoringService` / `TechnicianScoringServiceImpl`)**: Chấm điểm các kỹ thuật viên có `ROLE_TECHNICIAN` và `UserStatus.ACTIVE` dựa trên: tính sẵn sàng, khối lượng công việc hiện tại (`activeWorkload < maxActiveWorkload`), kinh nghiệm xử lý danh mục tương ứng từ `request_assignments`, và hiệu suất/đánh giá từ `feedbacks`.
- **Tầng điều phối Hybrid (`SmartRequestService` / `SmartRequestServiceImpl`)**: Sử dụng khóa theo từng `requestId` (`ReentrantLock`) và `@Transactional` để chống race condition / phân công trùng. Tự động phân công khi đủ điều kiện, hoặc fallback an toàn sang Admin phân công thủ công.

---

## 2. Danh sách file đã tạo

1. `src/main/java/com/donga/qlhotro/config/SmartAiProperties.java`
2. `src/main/java/com/donga/qlhotro/dto/SmartAnalysisResultDTO.java`
3. `src/main/java/com/donga/qlhotro/dto/TechnicianScoreDTO.java`
4. `src/main/java/com/donga/qlhotro/dto/SmartDashboardDTO.java`
5. `src/main/java/com/donga/qlhotro/ai/AiClientException.java`
6. `src/main/java/com/donga/qlhotro/ai/AiIntegrationService.java`
7. `src/main/java/com/donga/qlhotro/ai/AiIntegrationServiceImpl.java`
8. `src/main/java/com/donga/qlhotro/service/TechnicianScoringService.java`
9. `src/main/java/com/donga/qlhotro/service/impl/TechnicianScoringServiceImpl.java`
10. `src/main/java/com/donga/qlhotro/service/SmartRequestService.java`
11. `src/main/java/com/donga/qlhotro/service/impl/SmartRequestServiceImpl.java`
12. `src/main/java/com/donga/qlhotro/api/SmartRequestApiController.java`
13. `src/test/java/com/donga/qlhotro/SmartRequestModuleTest.java`
14. `.env.example`
15. `SMART_REQUEST_IMPLEMENTATION_REPORT.md`

---

## 3. Danh sách file đã chỉnh sửa

1. `src/main/resources/application.properties` — Bổ sung cấu hình `smart.ai.*` liên kết biến môi trường.
2. `src/main/java/com/donga/qlhotro/config/SecurityConfig.java` — Phân quyền cho `/api/smart-requests/**`.
3. `src/main/resources/static/css/design-system.css` — Bổ sung CSS cho Smart Request (giữ nguyên bảng màu `#2563eb`, `#1d4ed8`, `#f8fafc`, `#0f1f3d`).
4. `src/main/resources/templates/create-request.html` — Bổ sung khu vực `SMART REQUEST – AI ĐANG PHÂN TÍCH YÊU CẦU`.
5. `src/main/resources/static/js/create-request.js` — Gọi `/api/smart-requests/{id}/process` sau khi tạo yêu cầu thành công và hiển thị tiến trình/kết quả an toàn cho sinh viên.
6. `src/main/resources/templates/technician-requests.html` — Thêm cột `Nguồn phân công`.
7. `src/main/resources/static/js/technician-requests.js` — Hiển thị badge `AI Tự động` / `Admin Thủ công`.
8. `src/main/resources/templates/admin-requests.html` — Thêm Smart Request Dashboard strip, bộ lọc nguồn phân công và thời gian, cột `Nguồn`.
9. `src/main/resources/static/js/admin-requests.js` — Tải thống kê thực từ `/api/smart-requests/dashboard`, lọc nguồn/thời gian, nút `Phân tích AI`, và hiển thị điểm/tải công việc kỹ thuật viên trong modal phân công.
10. `src/main/resources/templates/request-detail.html` — Thêm khu vực `AI ANALYSIS RESULT` và modal phân công thủ công cho Admin.
11. `src/main/resources/static/js/request-detail.js` — Tải phân tích AI theo vai trò, ẩn dữ liệu nhạy cảm với sinh viên, xử lý nút `PHÂN CÔNG THỦ CÔNG`, và lọc bỏ marker kỹ thuật `[SMART_AI_DATA]` khỏi timeline hiển thị.

---

## 4. Các API mới

| Method | Endpoint | Quyền truy cập | Chức năng |
|---|---|---|---|
| `POST` | `/api/smart-requests/{id}/process` | `ADMIN` hoặc chủ sở hữu yêu cầu | Chạy phân tích AI và tự động phân công (hoặc fallback) |
| `GET` | `/api/smart-requests/{id}/analysis` | `ADMIN`, `TECHNICIAN` (được giao), `STUDENT` (chủ sở hữu) | Lấy kết quả phân tích AI (đã lọc theo vai trò) |
| `GET` | `/api/smart-requests/dashboard` | `ADMIN` | Thống kê Smart Request thực tế từ DB |
| `GET` | `/api/smart-requests/technicians/scores` | `ADMIN` | Chấm điểm & tải công việc các kỹ thuật viên |
| `GET` | `/api/smart-requests/sources?ids=...` | `ADMIN`, `TECHNICIAN` | Lấy nguồn phân công (`AI_AUTO`, `ADMIN_MANUAL`, `PENDING_MANUAL`, `AI_FAILED`) |
| `POST` | `/api/smart-requests/{id}/manual-assign` | `ADMIN` | Phân công thủ công nối trực tiếp vào `SupportRequestService.assignRequest` |

---

## 5. Các chức năng Backend hoàn thành

- **HOÀN THÀNH VÀ ĐÃ KIỂM THỬ**:
  - `AiIntegrationServiceImpl`: Kiểm tra cấu hình, tạo prompt chuẩn, gọi API Gemini/OpenAI, xử lý timeout/lỗi kết nối/HTTP error/JSON sai định dạng, kiểm tra hợp lệ danh mục và mức độ ưu tiên.
  - `TechnicianScoringServiceImpl`: Loại bỏ KTV không `ACTIVE` hoặc quá tải, chấm điểm theo tải công việc, kinh nghiệm danh mục, hiệu suất/đánh giá, sắp xếp ổn định.
  - `SmartRequestServiceImpl`: Điều phối hybrid, chống race condition với `ReentrantLock`, ghi lịch sử vào `request_history`, tạo `request_assignments` với prefix `[AI_AUTO]`, gửi thông báo cho Admin/KTV/Sinh viên.
  - Bảo mật & phân quyền theo vai trò trên API và Service.
- **BỊ GIỚI HẠN DO THIẾU CẤU HÌNH BÊN NGOÀI**:
  - Gọi API mô hình AI thực tế qua mạng (yêu cầu biến môi trường `SMART_AI_API_KEY` hợp lệ và kết nối Internet khi vận hành).

---

## 6. Các chức năng Frontend hoàn thành

- **ĐÃ TRIỂN KHAI NHƯNG CHƯA KIỂM THỬ ĐƯỢC** (chưa chạy browser E2E với MySQL/XAMPP trực tiếp trong phiên này; đã kiểm tra cấu trúc HTML/JS và tích hợp endpoint):
  - Giao diện Sinh viên (`create-request.html`, `create-request.js`): Khu vực `SMART REQUEST – AI ĐANG PHÂN TÍCH YÊU CẦU` với các bước trạng thái và thông báo thân thiện.
  - Giao diện Kỹ thuật viên (`technician-requests.html`, `technician-requests.js`): Cột `Nguồn phân công` phân biệt `AI Tự động` và `Admin Thủ công`.
  - Giao diện Admin (`admin-requests.html`, `admin-requests.js`): Smart Request Dashboard 6 chỉ số thực, bộ lọc nguồn phân công & thời gian, bảng điểm KTV trong modal phân công.
  - Giao diện Chi tiết (`request-detail.html`, `request-detail.js`): Khu vực `AI ANALYSIS RESULT`, cảnh báo fallback và nút `PHÂN CÔNG THỦ CÔNG` nối vào quy trình phân công thật.

---

## 7. Cơ chế AI tự động phân công

1. Yêu cầu được lưu ở trạng thái `PENDING` trước khi phân tích AI (đảm bảo không mất dữ liệu).
2. AI phân tích tiêu đề, mô tả, danh mục, phòng, thiết bị, độ ưu tiên và trả về JSON có cấu trúc.
3. Spring Boot xác thực `suggestedCategory` tồn tại trong `categories` (`ACTIVE`) và `suggestedPriority` thuộc `Priority`.
4. Kiểm tra `confidence >= smart.ai.confidence-threshold` (mặc định `0.65`).
5. `TechnicianScoringService` chọn kỹ thuật viên `ACTIVE`, `activeWorkload < maxActiveWorkload` có điểm cao nhất (ưu tiên tải thấp hơn nếu bằng điểm).
6. Trong transaction có lock, chuyển trạng thái `PENDING -> ASSIGNED`, tạo `RequestAssignment` (gắn `[AI_AUTO]`), ghi `request_history` (`AI_BẮT_ĐẦU_PHÂN_TÍCH`, `AI_PHÂN_TÍCH_THÀNH_CÔNG`, `AI_ĐỀ_XUẤT_KỸ_THUẬT_VIÊN`, `AI_TỰ_ĐỘNG_PHÂN_CÔNG`) và gửi thông báo.

---

## 8. Cơ chế fallback thủ công

Kích hoạt tự động trong mọi trường hợp: thiếu `SMART_AI_API_KEY` (`NOT_CONFIGURED`), `TIMEOUT`, `CONNECTION_ERROR`, `HTTP_ERROR`, `INVALID_RESPONSE`, `LOW_CONFIDENCE`, hoặc `NO_TECHNICIAN`.
- Yêu cầu giữ nguyên ở trạng thái `PENDING` (không tạo trạng thái mới, không tạo assignment lỗi).
- Ghi nhận `AI_PHÂN_TÍCH_THẤT_BẠI` / `AI_CHUYỂN_PHÂN_CÔNG_THỦ_CÔNG` kèm lý do vào `request_history`.
- Gửi thông báo cho toàn bộ `ROLE_ADMIN` đang `ACTIVE`.
- Admin tiếp nhận và phân công thủ công bình thường qua `/admin/requests` hoặc nút `PHÂN CÔNG THỦ CÔNG` tại `/requests/{id}`.

---

## 9. Cơ chế bảo mật

- `SecurityConfig` + `@PreAuthorize` giới hạn `/api/smart-requests/dashboard`, `/api/smart-requests/technicians/**`, `/api/smart-requests/*/manual-assign` chỉ cho `ROLE_ADMIN`.
- Kiểm tra ownership: Sinh viên chỉ kích hoạt/xem được yêu cầu của chính mình; Kỹ thuật viên chỉ xem được yêu cầu đang được phân công cho mình.
- Ẩn thông tin nội bộ (`matchScore`, `probableCause`, `initialGuidance`, lỗi kỹ thuật chi tiết của AI) khỏi phản hồi trả về cho `ROLE_STUDENT`.
- AI không có quyền truy cập trực tiếp database hay bỏ qua Spring Security.

---

## 10. Kết quả kiểm thử

Lệnh chạy: `mvn test "-DargLine=-javaagent:C:/Users/admin/.m2/repository/net/bytebuddy/byte-buddy-agent/1.14.19/byte-buddy-agent-1.14.19.jar"`

- `SecurityAndControllerUnitTest`: 2/2 passed
- `SlaAndReportServiceTest`: 2/2 passed
- `SmartRequestModuleTest`: 7/7 passed
- `SupportRequestSecurityServiceTest`: 4/4 passed
- `SupportRequestWorkflowTest`: 4/4 passed
- **Tổng cộng**: **19/19 tests passed**, 0 failures, 0 errors, 0 skipped.

---

## 11. Kết quả Maven build

Lệnh chạy: `mvn package "-DargLine=-javaagent:C:/Users/admin/.m2/repository/net/bytebuddy/byte-buddy-agent/1.14.19/byte-buddy-agent-1.14.19.jar"`
- Kết quả: **BUILD SUCCESS** (biên dịch 131 file nguồn chính, 5 file test, đóng gói `target/qlhotro-0.0.1-SNAPSHOT.jar` thành công).

---

## 12. Các lỗi còn tồn tại & giới hạn

1. **Giới hạn cấu hình bên ngoài**: Chưa có `SMART_AI_API_KEY` trong môi trường chạy hiện tại nên chưa kiểm thử kết nối trực tiếp tới API Gemini/OpenAI thật; khi không có key, hệ thống tự động fallback sang phân công thủ công như thiết kế.
2. **Giới hạn schema database**: Bảng `users` không có cột chuyên môn (`specialty`) và `support_requests` không có cột riêng cho AI metadata nên:
   - Chuyên môn kỹ thuật viên được suy luận từ lịch sử `request_assignments` theo `category`.
   - Kết quả phân tích AI được lưu bền vững trong `request_history.note` (kèm marker `[SMART_AI_DATA]`) kết hợp cache bộ nhớ `ConcurrentHashMap`.
3. **Kiểm thử giao diện trực tiếp trên trình duyệt**: Chưa chạy phiên Spring Boot kết nối MySQL/XAMPP thực tế để click kiểm thử UI trong trình duyệt.

---

## 13. Hướng dẫn cấu hình AI

Tham khảo file `.env.example` tại thư mục gốc dự án. Thiết lập các biến môi trường trước khi khởi chạy ứng dụng:

```powershell
$env:SMART_AI_ENABLED="true"
$env:SMART_AI_PROVIDER="gemini"
$env:SMART_AI_ENDPOINT="https://generativelanguage.googleapis.com/v1beta/models"
$env:SMART_AI_MODEL="gemini-2.0-flash"
$env:SMART_AI_API_KEY="<your-api-key>"
$env:SMART_AI_TIMEOUT_MS="10000"
$env:SMART_AI_CONFIDENCE_THRESHOLD="0.65"
$env:SMART_AI_MAX_ACTIVE_WORKLOAD="8"
```

---

## 14. Hướng dẫn chạy hệ thống

1. Khởi động MySQL trong XAMPP (database `qlhotrotruonghoc` tại `localhost:3306`).
2. Cấu hình biến môi trường AI (nếu muốn bật AI tự động; nếu bỏ trống `SMART_AI_API_KEY`, hệ thống vẫn chạy bình thường và chuyển phân công thủ công).
3. Chạy ứng dụng:
   ```bash
   mvn spring-boot:run
   ```
4. Truy cập `http://localhost:8080` và đăng nhập bằng tài khoản `sv001`, `kt001`, hoặc `admin`.

---

## 15. Xác nhận database không bị thay đổi cấu trúc

- Không tạo mới bất kỳ `@Entity` hay bảng nào.
- Không thêm/xóa cột, không thay đổi kiểu dữ liệu hay khóa ngoại trên các bảng hiện có (`support_requests`, `request_assignments`, `request_history`, `notifications`, `categories`, `users`, `feedbacks`, `sla_configs`, `rooms`, `devices`, `roles`, `user_roles`, `request_attachments`).
- Không chạy bất kỳ câu lệnh `ALTER`, `DROP`, `TRUNCATE` nào.
