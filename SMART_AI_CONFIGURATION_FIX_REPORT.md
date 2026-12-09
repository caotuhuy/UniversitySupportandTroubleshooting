# BÁO CÁO KHẮC PHỤC CẤU HÌNH SMART_AI_API_KEY — EAUT SUPPORT

## 1. Nguyên nhân gốc rễ

Qua kiểm tra trực tiếp mã nguồn (`SmartAiProperties.java`, `AiIntegrationServiceImpl.java`, `application.properties`, `.env.example`) và các biến môi trường Windows (`Process`, `User`, `Machine`):

1. **Chưa có biến môi trường `SMART_AI_API_KEY`** (cũng như `GEMINI_API_KEY`, `OPENAI_API_KEY`) được thiết lập trên hệ thống (`NOT_SET` ở cả 3 phạm vi `Process`, `User`, `Machine`) và chưa có file `.env` tại thư mục gốc dự án.
2. **Spring Boot chưa tự động nạp file `.env`**: Trước khi sửa, `application.properties` chỉ có `smart.ai.api-key=${SMART_AI_API_KEY:}` mà chưa khai báo `spring.config.import=optional:file:.env[.properties]`, nên ngay cả khi người dùng tạo file `.env` theo hướng dẫn trong `.env.example`, Spring Boot vẫn không đọc được khóa từ `.env`.
3. **Chưa hỗ trợ fallback tên biến môi trường và chuẩn hóa chuỗi**: Chưa fallback sang `GEMINI_API_KEY` / `OPENAI_API_KEY` và chưa tự động cắt khoảng trắng / dấu ngoặc kép thừa xung quanh API Key.

---

## 2. Các thay đổi đã thực hiện

1. **`src/main/resources/application.properties`**:
   - Bổ sung `spring.config.import=optional:file:.env[.properties],optional:file:../.env[.properties]` để Spring Boot tự động nạp file `.env` nếu tồn tại.
   - Cập nhật `smart.ai.api-key=${SMART_AI_API_KEY:${GEMINI_API_KEY:${OPENAI_API_KEY:}}}` để ưu tiên `SMART_AI_API_KEY` và hỗ trợ fallback sang `GEMINI_API_KEY` / `OPENAI_API_KEY`.
2. **`src/main/java/com/donga/qlhotro/config/SmartAiProperties.java`**:
   - Chuẩn hóa `setApiKey(...)` (trim khoảng trắng và loại bỏ dấu ngoặc kép/đơn bao quanh nếu có).
   - Bổ sung `@PostConstruct` ghi log trạng thái cấu hình AI khi khởi động (`apiKeyConfigured=true/false`, không ghi giá trị API Key ra log).
3. **`src/main/java/com/donga/qlhotro/ai/AiIntegrationServiceImpl.java`**:
   - Thông báo rõ cách khắc phục khi thiếu `SMART_AI_API_KEY` (đặt biến môi trường Windows hoặc tạo file `.env`).
   - Phân loại rõ lỗi HTTP `401/403` (API Key không hợp lệ) và `429` (vượt giới hạn truy vấn/quota) để chuyển fallback thủ công với lý do minh bạch.
4. **`src/main/java/com/donga/qlhotro/api/SmartRequestApiController.java`**:
   - Thêm endpoint `GET /api/smart-requests/config-status` (`ROLE_ADMIN`) trả về `{ aiConfigured, aiProvider, aiModel }` (không trả về API Key).
5. **`.gitignore` và `.env.example`**:
   - Thêm `.env` và `.env.*` (giữ `!.env.example`) vào `.gitignore` để tránh commit nhầm API Key lên Git.
   - Cập nhật hướng dẫn cấu hình trong `.env.example` cho cả hai cách: file `.env` và lệnh `setx` trên Windows.
6. **`src/test/java/com/donga/qlhotro/SmartRequestModuleTest.java`**:
   - Bổ sung test `smartAiProperties_trimsAndUnquotesApiKey`.

---

## 3. Trạng thái xác minh theo từng hạng mục

| Hạng mục | Trạng thái | Chi tiết thực tế |
|---|---|---|
| **Đã sửa cấu hình** | **HOÀN THÀNH** | Đã cập nhật `application.properties`, `SmartAiProperties`, `AiIntegrationServiceImpl`, `SmartRequestApiController`, `.env.example`, `.gitignore`. |
| **Đã nhận diện được API Key** | **CHƯA CÓ KEY TRONG MÔI TRƯỜNG** | Trong môi trường hiện tại chưa có `SMART_AI_API_KEY` (hoặc file `.env`), nên `SmartAiProperties.isConfigured()` trả về `false` đúng thiết kế. Cơ chế binding qua biến môi trường và trim/unquote đã được kiểm thử bằng unit test. |
| **Đã kết nối thành công tới AI provider** | **CHƯA THỰC HIỆN ĐƯỢC (THIẾU API KEY)** | Không thể gọi API Gemini/OpenAI thực tế khi chưa có `SMART_AI_API_KEY` hợp lệ và kết nối mạng ra ngoài từ sandbox. Không giả lập kết nối thành công. |
| **Đã phân tích thành công một yêu cầu thực tế** | **ĐÃ KIỂM THỬ QUA MOCK / CHƯA TEST LIVE API** | Luồng parse JSON, validate danh mục/độ ưu tiên/độ tin cậy và tự động phân công đã pass trong `SmartRequestModuleTest`; chưa test live API do thiếu key. |
| **Đã kiểm thử thành công phân công thủ công khi AI lỗi** | **HOÀN THÀNH VÀ ĐÃ KIỂM THỬ** | Đã kiểm thử trong `SmartRequestModuleTest` các trường hợp `NOT_CONFIGURED`, `TIMEOUT`, `LOW_CONFIDENCE`: yêu cầu giữ nguyên `PENDING`, không tạo phân công trùng, thông báo tới Admin và giữ nguyên quy trình phân công thủ công. |

---

## 4. Kết quả Maven Build & Test

- Lệnh: `mvn package "-DargLine=-javaagent:C:/Users/admin/.m2/repository/net/bytebuddy/byte-buddy-agent/1.14.19/byte-buddy-agent-1.14.19.jar"`
- Tổng số test: **20/20 passed** (`SecurityAndControllerUnitTest`: 2, `SlaAndReportServiceTest`: 2, `SmartRequestModuleTest`: 8, `SupportRequestSecurityServiceTest`: 4, `SupportRequestWorkflowTest`: 4), 0 failures, 0 errors.
- Kết quả build: **BUILD SUCCESS**.

---

## 5. Hướng dẫn kích hoạt AI ngay trên máy của bạn

Chọn **1 trong 2 cách** sau (không cần sửa code):

**Cách 1 — Tạo file `.env` tại thư mục gốc dự án** (`D:\Bai_Tap_Lon\Cong_Nghe_Java\GitDesktop\UniversitySupportandTroubleshooting\.env`):
```env
SMART_AI_ENABLED=true
SMART_AI_PROVIDER=gemini
SMART_AI_ENDPOINT=https://generativelanguage.googleapis.com/v1beta/models
SMART_AI_MODEL=gemini-2.0-flash
SMART_AI_API_KEY=AIza...your_real_key...
```

**Cách 2 — Đặt biến môi trường Windows**:
```powershell
setx SMART_AI_API_KEY "AIza...your_real_key..."
```
Sau đó **đóng và mở lại** IDE/terminal, khởi động lại ứng dụng (`mvn spring-boot:run`), kiểm tra log khởi động có dòng `apiKeyConfigured=true`.
