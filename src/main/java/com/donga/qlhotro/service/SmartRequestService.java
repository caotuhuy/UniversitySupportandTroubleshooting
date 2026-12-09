package com.donga.qlhotro.service;

import com.donga.qlhotro.dto.SmartAnalysisResultDTO;
import com.donga.qlhotro.dto.SmartDashboardDTO;
import com.donga.qlhotro.dto.TechnicianScoreDTO;

import java.util.List;
import java.util.Map;

public interface SmartRequestService {

    /**
     * Phân tích yêu cầu bằng AI và thực hiện tự động phân công nếu đủ điều kiện,
     * hoặc fallback sang phân công thủ công bởi Admin.
     */
    SmartAnalysisResultDTO processSmartRequest(Long requestId);

    /**
     * Lấy kết quả phân tích AI và nguồn phân công của một yêu cầu (có kiểm soát phân quyền).
     */
    SmartAnalysisResultDTO getAnalysisForRequest(Long requestId);

    /**
     * Lấy thống kê Smart Request thực tế cho Admin Dashboard.
     */
    SmartDashboardDTO getSmartDashboard();

    /**
     * Lấy bảng điểm kỹ thuật viên cho Admin khi phân công thủ công.
     */
    List<TechnicianScoreDTO> getTechnicianScores(Long requestId, Long categoryId, String requiredSpecialty);

    /**
     * Lấy bản đồ nguồn phân công theo danh sách requestIds để hiển thị trên bảng danh sách.
     */
    Map<Long, String> getAssignmentSourcesForRequests(List<Long> requestIds);
}
