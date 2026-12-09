package com.donga.qlhotro.ai;

import com.donga.qlhotro.config.SmartAiProperties;
import com.donga.qlhotro.entity.Category;
import com.donga.qlhotro.entity.SupportRequest;
import com.donga.qlhotro.enums.Priority;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class AiIntegrationServiceImpl implements AiIntegrationService {

    private static final Logger log = LoggerFactory.getLogger(AiIntegrationServiceImpl.class);

    private final SmartAiProperties properties;
    private final ObjectMapper objectMapper;
    private volatile HttpClient httpClient;

    public AiIntegrationServiceImpl(SmartAiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            synchronized (this) {
                client = this.httpClient;
                if (client == null) {
                    client = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofMillis(Math.max(properties.getTimeoutMs(), 1000)))
                            .build();
                    this.httpClient = client;
                }
            }
        }
        return client;
    }

    @Override
    public AiRawAnalysis analyzeRequest(SupportRequest request, List<Category> activeCategories) {
        if (!properties.isEnabled()) {
            throw new AiClientException(AiClientException.ReasonCode.NOT_CONFIGURED,
                    "Dịch vụ AI đang bị tắt trong cấu hình (smart.ai.enabled=false).");
        }
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new AiClientException(AiClientException.ReasonCode.NOT_CONFIGURED,
                    "Chưa cấu hình SMART_AI_API_KEY (hãy đặt biến môi trường Windows SMART_AI_API_KEY hoặc tạo file .env từ .env.example rồi khởi động lại ứng dụng).");
        }

        String prompt = buildPrompt(request, activeCategories);
        String provider = properties.getProvider() != null ? properties.getProvider().trim().toLowerCase() : "gemini";

        String rawModelText;
        if ("openai".equals(provider)) {
            rawModelText = callOpenAiCompatible(prompt);
        } else {
            rawModelText = callGemini(prompt);
        }

        return parseAndValidateResponse(rawModelText, activeCategories);
    }

    protected String sendHttpRequest(HttpRequest httpRequest) {
        try {
            HttpResponse<String> response = getHttpClient().send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                int code = response.statusCode();
                log.warn("AI provider returned HTTP {}: {}", code, truncate(response.body(), 300));
                if (code == 401 || code == 403) {
                    throw new AiClientException(AiClientException.ReasonCode.HTTP_ERROR,
                            "API Key AI không hợp lệ hoặc không có quyền truy cập (HTTP " + code + ").");
                }
                if (code == 429) {
                    throw new AiClientException(AiClientException.ReasonCode.HTTP_ERROR,
                            "API AI đã vượt giới hạn truy vấn / quota (HTTP 429).");
                }
                throw new AiClientException(AiClientException.ReasonCode.HTTP_ERROR,
                        "AI provider trả về mã lỗi HTTP " + code);
            }
            return response.body();
        } catch (HttpTimeoutException e) {
            throw new AiClientException(AiClientException.ReasonCode.TIMEOUT,
                    "Kết nối tới dịch vụ AI quá thời gian chờ (" + properties.getTimeoutMs() + "ms).", e);
        } catch (IOException e) {
            throw new AiClientException(AiClientException.ReasonCode.CONNECTION_ERROR,
                    "Không thể kết nối tới dịch vụ AI: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiClientException(AiClientException.ReasonCode.CONNECTION_ERROR,
                    "Yêu cầu tới dịch vụ AI bị gián đoạn.", e);
        }
    }

    private String callGemini(String prompt) {
        try {
            String baseEndpoint = properties.getEndpoint().replaceAll("/+$", "");
            String url = baseEndpoint + "/" + properties.getModel() + ":generateContent?key=" + properties.getApiKey();

            Map<String, Object> generationConfig = new LinkedHashMap<>();
            generationConfig.put("temperature", 0.2);
            generationConfig.put("responseMimeType", "application/json");

            Map<String, Object> part = Map.of("text", prompt);
            Map<String, Object> content = Map.of("parts", List.of(part));

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("contents", List.of(content));
            payload.put("generationConfig", generationConfig);

            String bodyJson = objectMapper.writeValueAsString(payload);
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(Math.max(properties.getTimeoutMs(), 1000)))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson))
                    .build();

            String responseBody = sendHttpRequest(httpRequest);
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (textNode.isMissingNode() || textNode.asText().isBlank()) {
                throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                        "Phản hồi từ Gemini không chứa nội dung phân tích.");
            }
            return textNode.asText();
        } catch (AiClientException e) {
            throw e;
        } catch (Exception e) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "Lỗi xử lý phản hồi từ Gemini: " + e.getMessage(), e);
        }
    }

    private String callOpenAiCompatible(String prompt) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", properties.getModel());
            payload.put("temperature", 0.2);
            payload.put("response_format", Map.of("type", "json_object"));
            payload.put("messages", List.of(
                    Map.of("role", "system", "content", "Bạn là trợ lý điều phối sự cố CNTT đại học. Chỉ trả về JSON hợp lệ."),
                    Map.of("role", "user", "content", prompt)
            ));

            String bodyJson = objectMapper.writeValueAsString(payload);
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(properties.getEndpoint()))
                    .timeout(Duration.ofMillis(Math.max(properties.getTimeoutMs(), 1000)))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + properties.getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson))
                    .build();

            String responseBody = sendHttpRequest(httpRequest);
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode textNode = root.path("choices").path(0).path("message").path("content");
            if (textNode.isMissingNode() || textNode.asText().isBlank()) {
                throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                        "Phản hồi từ OpenAI-compatible API không chứa nội dung phân tích.");
            }
            return textNode.asText();
        } catch (AiClientException e) {
            throw e;
        } catch (Exception e) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "Lỗi xử lý phản hồi từ AI API: " + e.getMessage(), e);
        }
    }

    protected AiRawAnalysis parseAndValidateResponse(String rawText, List<Category> activeCategories) {
        if (rawText == null || rawText.isBlank()) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "Mô hình AI trả về nội dung rỗng.");
        }

        String cleaned = stripMarkdownFences(rawText);
        JsonNode json;
        try {
            json = objectMapper.readTree(cleaned);
        } catch (Exception e) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "Mô hình AI trả về dữ liệu không đúng định dạng JSON.", e);
        }

        if (!json.isObject()) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "JSON trả về từ AI phải là một object.");
        }

        String summary = textOrNull(json, "summary");
        String suggestedCategory = textOrNull(json, "suggestedCategory");
        String suggestedPriority = textOrNull(json, "suggestedPriority");
        String requiredSpecialty = textOrNull(json, "requiredSpecialty");
        String probableCause = textOrNull(json, "probableCause");
        String initialGuidance = textOrNull(json, "initialGuidance");

        if (summary == null || summary.isBlank()) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "Kết quả AI thiếu trường bắt buộc 'summary'.");
        }

        JsonNode confNode = json.get("confidence");
        if (confNode == null || !confNode.isNumber()) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "Kết quả AI thiếu trường số 'confidence'.");
        }
        double confidence = Math.max(0.0, Math.min(1.0, confNode.asDouble()));

        // Validate category strictly against DB categories (do not allow AI to invent categories)
        String matchedCategory = matchCategoryName(suggestedCategory, activeCategories);
        if (matchedCategory == null) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "Danh mục AI đề xuất ('" + suggestedCategory + "') không tồn tại trong hệ thống.");
        }

        // Validate priority strictly against Priority enum
        String normalizedPriority = normalizePriority(suggestedPriority);
        if (normalizedPriority == null) {
            throw new AiClientException(AiClientException.ReasonCode.INVALID_RESPONSE,
                    "Mức độ ưu tiên AI đề xuất ('" + suggestedPriority + "') không hợp lệ.");
        }

        if (requiredSpecialty == null || requiredSpecialty.isBlank()) {
            requiredSpecialty = "GENERAL";
        }

        return new AiRawAnalysis(
                summary.trim(),
                matchedCategory,
                normalizedPriority,
                requiredSpecialty.trim().toUpperCase(),
                probableCause != null ? probableCause.trim() : "",
                initialGuidance != null ? initialGuidance.trim() : "",
                confidence
        );
    }

    private String buildPrompt(SupportRequest request, List<Category> activeCategories) {
        String categoryList = activeCategories.stream()
                .map(Category::getName)
                .collect(Collectors.joining(", "));

        String currentCategory = request.getCategory() != null ? request.getCategory().getName() : "Chưa chọn";
        String roomInfo = request.getRoom() != null
                ? request.getRoom().getRoomCode() + " - " + request.getRoom().getRoomName()
                : "Không xác định";
        String deviceInfo = request.getDevice() != null
                ? request.getDevice().getDeviceCode() + " - " + request.getDevice().getDeviceName() + " (" + request.getDevice().getDeviceType() + ")"
                : "Không xác định";
        String currentPriority = request.getPriority() != null ? request.getPriority().name() : "MEDIUM";

        return """
                Bạn là hệ thống AI phân tích sự cố hỗ trợ kỹ thuật tại Trường Đại học Công nghệ Đông Á (EAUT SUPPORT).
                Hãy phân tích yêu cầu hỗ trợ sau và trả về DUY NHẤT một JSON object hợp lệ (không giải thích thêm).

                THÔNG TIN YÊU CẦU:
                - Tiêu đề: %s
                - Mô tả chi tiết: %s
                - Danh mục người dùng chọn: %s
                - Phòng học / Vị trí: %s
                - Thiết bị liên quan: %s
                - Mức độ ưu tiên người dùng chọn: %s

                DANH MỤC HỢP LỆ TRONG HỆ THỐNG (bắt buộc chọn đúng 1 tên trong danh sách này):
                [%s]

                MỨC ĐỘ ƯU TIÊN HỢP LỆ: [LOW, MEDIUM, HIGH, URGENT]
                CHUYÊN MÔN KỸ THUẬT HỢP LỆ: [NETWORK, HARDWARE, PROJECTOR, ACCOUNT, SOFTWARE, FACILITY, GENERAL]

                ĐỊNH DẠNG JSON BẮT BUỘC:
                {
                  "summary": "Tóm tắt ngắn gọn sự cố bằng tiếng Việt (tối đa 2 câu)",
                  "suggestedCategory": "Tên chính xác 1 danh mục trong danh sách hợp lệ",
                  "suggestedPriority": "LOW | MEDIUM | HIGH | URGENT",
                  "requiredSpecialty": "NETWORK | HARDWARE | PROJECTOR | ACCOUNT | SOFTWARE | FACILITY | GENERAL",
                  "probableCause": "Nguyên nhân có khả năng xảy ra bằng tiếng Việt",
                  "initialGuidance": "Hướng xử lý ban đầu cho kỹ thuật viên bằng tiếng Việt",
                  "confidence": 0.85
                }
                """.formatted(
                nullSafe(request.getTitle()),
                nullSafe(request.getDescription()),
                currentCategory,
                roomInfo,
                deviceInfo,
                currentPriority,
                categoryList
        );
    }

    private String matchCategoryName(String suggested, List<Category> categories) {
        if (suggested == null || suggested.isBlank() || categories == null || categories.isEmpty()) {
            return null;
        }
        String trimmed = suggested.trim();
        for (Category c : categories) {
            if (c.getName() != null && c.getName().equalsIgnoreCase(trimmed)) {
                return c.getName();
            }
        }
        // Partial match fallback against real DB categories
        String lower = trimmed.toLowerCase();
        for (Category c : categories) {
            if (c.getName() != null && (c.getName().toLowerCase().contains(lower) || lower.contains(c.getName().toLowerCase()))) {
                return c.getName();
            }
        }
        return null;
    }

    private String normalizePriority(String priority) {
        if (priority == null || priority.isBlank()) {
            return null;
        }
        try {
            return Priority.valueOf(priority.trim().toUpperCase()).name();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String stripMarkdownFences(String text) {
        String s = text.trim();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            if (firstNewline != -1) {
                s = s.substring(firstNewline + 1);
            }
            if (s.endsWith("```")) {
                s = s.substring(0, s.length() - 3);
            }
        }
        return s.trim();
    }

    private String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return null;
        return child.asText();
    }

    private String nullSafe(String s) {
        return s == null ? "" : s;
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
