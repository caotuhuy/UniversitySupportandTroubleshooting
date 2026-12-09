package com.donga.qlhotro.ai;

import com.donga.qlhotro.entity.Category;
import com.donga.qlhotro.entity.SupportRequest;

import java.util.List;

public interface AiIntegrationService {

    /**
     * Phân tích yêu cầu hỗ trợ bằng mô hình AI thực tế.
     *
     * @param request             Yêu cầu hỗ trợ cần phân tích
     * @param activeCategories    Danh sách danh mục hợp lệ trong hệ thống
     * @return Kết quả phân tích có cấu trúc đã được chuẩn hóa
     * @throws AiClientException nếu AI chưa cấu hình, timeout, lỗi kết nối hoặc trả về sai định dạng
     */
    AiRawAnalysis analyzeRequest(SupportRequest request, List<Category> activeCategories);

    record AiRawAnalysis(
            String summary,
            String suggestedCategory,
            String suggestedPriority,
            String requiredSpecialty,
            String probableCause,
            String initialGuidance,
            double confidence
    ) {
    }
}
