package com.donga.qlhotro.api;

import com.donga.qlhotro.dto.ApiResponse;
import com.donga.qlhotro.dto.SmartAnalysisResultDTO;
import com.donga.qlhotro.dto.SmartDashboardDTO;
import com.donga.qlhotro.dto.SupportRequestResponseDTO;
import com.donga.qlhotro.dto.TechnicianScoreDTO;
import com.donga.qlhotro.entity.User;
import com.donga.qlhotro.repository.UserRepository;
import com.donga.qlhotro.security.SecurityUtils;
import com.donga.qlhotro.service.SmartRequestService;
import com.donga.qlhotro.service.SupportRequestService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/smart-requests")
public class SmartRequestApiController {

    private final SmartRequestService smartRequestService;
    private final SupportRequestService supportRequestService;
    private final UserRepository userRepository;

    public SmartRequestApiController(SmartRequestService smartRequestService,
                                     SupportRequestService supportRequestService,
                                     UserRepository userRepository) {
        this.smartRequestService = smartRequestService;
        this.supportRequestService = supportRequestService;
        this.userRepository = userRepository;
    }

    @PostMapping("/{id}/process")
    public ResponseEntity<ApiResponse<SmartAnalysisResultDTO>> processSmartRequest(@PathVariable Long id) {
        SmartAnalysisResultDTO result = smartRequestService.processSmartRequest(id);
        return ResponseEntity.ok(ApiResponse.success("Đã hoàn tất xử lý Smart Request.", result));
    }

    @GetMapping("/{id}/analysis")
    public ResponseEntity<ApiResponse<SmartAnalysisResultDTO>> getAnalysis(@PathVariable Long id) {
        SmartAnalysisResultDTO result = smartRequestService.getAnalysisForRequest(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy kết quả phân tích AI thành công.", result));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/dashboard")
    public ResponseEntity<ApiResponse<SmartDashboardDTO>> getSmartDashboard() {
        SmartDashboardDTO dashboard = smartRequestService.getSmartDashboard();
        return ResponseEntity.ok(ApiResponse.success("Lấy thống kê Smart Request thành công.", dashboard));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/config-status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConfigStatus() {
        SmartDashboardDTO dashboard = smartRequestService.getSmartDashboard();
        Map<String, Object> status = Map.of(
                "aiConfigured", dashboard.isAiConfigured(),
                "aiProvider", dashboard.getAiProvider() != null ? dashboard.getAiProvider() : "",
                "aiModel", dashboard.getAiModel() != null ? dashboard.getAiModel() : ""
        );
        return ResponseEntity.ok(ApiResponse.success("Lấy trạng thái cấu hình AI thành công.", status));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/technicians/scores")
    public ResponseEntity<ApiResponse<List<TechnicianScoreDTO>>> getTechnicianScores(
            @RequestParam(required = false) Long requestId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String requiredSpecialty) {
        List<TechnicianScoreDTO> scores = smartRequestService.getTechnicianScores(requestId, categoryId, requiredSpecialty);
        return ResponseEntity.ok(ApiResponse.success("Lấy bảng điểm kỹ thuật viên thành công.", scores));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'TECHNICIAN')")
    @GetMapping("/sources")
    public ResponseEntity<ApiResponse<Map<Long, String>>> getAssignmentSources(@RequestParam String ids) {
        List<Long> requestIds = Arrays.stream(ids.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::valueOf)
                .collect(Collectors.toList());
        Map<Long, String> sources = smartRequestService.getAssignmentSourcesForRequests(requestIds);
        return ResponseEntity.ok(ApiResponse.success("Lấy nguồn phân công thành công.", sources));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/manual-assign")
    public ResponseEntity<ApiResponse<SupportRequestResponseDTO>> manualAssign(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        User currentUser = SecurityUtils.getCurrentUserOrThrow(userRepository);
        if (!body.containsKey("technicianId") || body.get("technicianId") == null) {
            throw new IllegalArgumentException("Vui lòng chọn kỹ thuật viên để phân công.");
        }
        Long technicianId = Long.valueOf(body.get("technicianId").toString());
        String note = body.getOrDefault("note", "").toString();
        SupportRequestResponseDTO updated = supportRequestService.assignRequest(id, technicianId, currentUser.getId(), note);
        return ResponseEntity.ok(ApiResponse.success("Phân công thủ công thành công.", updated));
    }
}
