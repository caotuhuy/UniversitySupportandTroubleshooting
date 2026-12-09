package com.donga.qlhotro.service.impl;

import com.donga.qlhotro.ai.AiClientException;
import com.donga.qlhotro.ai.AiIntegrationService;
import com.donga.qlhotro.config.SmartAiProperties;
import com.donga.qlhotro.dto.SmartAnalysisResultDTO;
import com.donga.qlhotro.dto.SmartDashboardDTO;
import com.donga.qlhotro.dto.TechnicianScoreDTO;
import com.donga.qlhotro.entity.*;
import com.donga.qlhotro.enums.*;
import com.donga.qlhotro.exception.ResourceNotFoundException;
import com.donga.qlhotro.repository.*;
import com.donga.qlhotro.security.SecurityUtils;
import com.donga.qlhotro.service.NotificationService;
import com.donga.qlhotro.service.SmartRequestService;
import com.donga.qlhotro.service.TechnicianScoringService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

@Service
public class SmartRequestServiceImpl implements SmartRequestService {

    private static final Logger log = LoggerFactory.getLogger(SmartRequestServiceImpl.class);
    public static final String SMART_DATA_MARKER = "[SMART_AI_DATA]";
    public static final String AI_AUTO_NOTE_PREFIX = "[AI_AUTO]";

    private final SupportRequestRepository supportRequestRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final RequestAssignmentRepository requestAssignmentRepository;
    private final RequestHistoryRepository requestHistoryRepository;
    private final NotificationService notificationService;
    private final AiIntegrationService aiIntegrationService;
    private final TechnicianScoringService technicianScoringService;
    private final SmartAiProperties properties;
    private final ObjectMapper objectMapper;

    private final ConcurrentHashMap<Long, SmartAnalysisResultDTO> analysisCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, ReentrantLock> requestLocks = new ConcurrentHashMap<>();

    public SmartRequestServiceImpl(SupportRequestRepository supportRequestRepository,
                                   CategoryRepository categoryRepository,
                                   UserRepository userRepository,
                                   RequestAssignmentRepository requestAssignmentRepository,
                                   RequestHistoryRepository requestHistoryRepository,
                                   NotificationService notificationService,
                                   AiIntegrationService aiIntegrationService,
                                   TechnicianScoringService technicianScoringService,
                                   SmartAiProperties properties,
                                   ObjectMapper objectMapper) {
        this.supportRequestRepository = supportRequestRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.requestAssignmentRepository = requestAssignmentRepository;
        this.requestHistoryRepository = requestHistoryRepository;
        this.notificationService = notificationService;
        this.aiIntegrationService = aiIntegrationService;
        this.technicianScoringService = technicianScoringService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public SmartAnalysisResultDTO processSmartRequest(Long requestId) {
        ReentrantLock lock = requestLocks.computeIfAbsent(requestId, id -> new ReentrantLock());
        lock.lock();
        try {
            SupportRequest request = supportRequestRepository.findById(requestId)
                    .orElseThrow(() -> new ResourceNotFoundException("Yêu cầu hỗ trợ", "id", requestId));

            Optional<User> currentUserOpt = SecurityUtils.getCurrentUser(userRepository);
            if (currentUserOpt.isPresent() && !SecurityUtils.isAdmin()) {
                User current = currentUserOpt.get();
                boolean isOwner = request.getRequester() != null && request.getRequester().getId().equals(current.getId());
                if (!isOwner) {
                    throw new AccessDeniedException("Bạn không có quyền kích hoạt phân tích AI cho yêu cầu này.");
                }
            }

            // Kiểm tra trạng thái hợp lệ để phân công
            if (request.getStatus() != RequestStatus.PENDING && request.getStatus() != RequestStatus.RECEIVED) {
                SmartAnalysisResultDTO existing = getOrBuildAnalysis(request);
                return sanitizeForCaller(existing);
            }

            // Chống phân công trùng: kiểm tra xem đã có assignment đang hiệu lực chưa
            Optional<RequestAssignment> existingAssignment = requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(requestId);
            if (existingAssignment.isPresent() && existingAssignment.get().getCompletedAt() == null) {
                SmartAnalysisResultDTO existing = getOrBuildAnalysis(request);
                return sanitizeForCaller(existing);
            }

            User actor = resolveSystemOrAdminActor(currentUserOpt.orElse(request.getRequester()));
            List<Category> activeCategories = categoryRepository.findAll().stream()
                    .filter(c -> c.getStatus() == CategoryStatus.ACTIVE)
                    .collect(Collectors.toList());
            if (activeCategories.isEmpty()) {
                activeCategories = categoryRepository.findAll();
            }

            saveHistory(request, actor, "AI_BẮT_ĐẦU_PHÂN_TÍCH",
                    request.getStatus().name(), request.getStatus().name(),
                    "Hệ thống Smart Request bắt đầu phân tích nội dung sự cố bằng AI.");

            SmartAnalysisResultDTO result = new SmartAnalysisResultDTO();
            result.setRequestId(request.getId());
            result.setRequestCode(request.getRequestCode());
            result.setProvider(properties.getProvider());
            result.setModel(properties.getModel());
            result.setAnalyzedAt(LocalDateTime.now());

            AiIntegrationService.AiRawAnalysis raw;
            try {
                raw = aiIntegrationService.analyzeRequest(request, activeCategories);
            } catch (AiClientException ex) {
                log.warn("AI analysis failed for request {}: [{}] {}", request.getRequestCode(), ex.getReasonCode(), ex.getMessage());
                result.setAnalysisStatus(ex.getReasonCode().name());
                result.setAssignmentSource(ex.getReasonCode() == AiClientException.ReasonCode.NOT_CONFIGURED
                        ? "PENDING_MANUAL" : "AI_FAILED");
                result.setFallbackReason(ex.getMessage());

                saveHistoryWithMetadata(request, actor, "AI_PHÂN_TÍCH_THẤT_BẠI",
                        request.getStatus().name(), request.getStatus().name(),
                        "AI không thể phân tích yêu cầu (" + ex.getReasonCode().name() + "): " + ex.getMessage(),
                        result);
                saveHistory(request, actor, "AI_CHUYỂN_PHÂN_CÔNG_THỦ_CÔNG",
                        request.getStatus().name(), request.getStatus().name(),
                        "Chuyển sang Admin phân công thủ công. Lý do: " + ex.getMessage());

                notifyAdminsManualFallback(request, ex.getMessage());
                analysisCache.put(requestId, result);
                return sanitizeForCaller(result);
            } catch (Exception ex) {
                log.error("Unexpected error during AI analysis for request {}", request.getRequestCode(), ex);
                result.setAnalysisStatus("FAILED");
                result.setAssignmentSource("AI_FAILED");
                result.setFallbackReason("Lỗi hệ thống khi phân tích AI: " + ex.getMessage());

                saveHistoryWithMetadata(request, actor, "AI_PHÂN_TÍCH_THẤT_BẠI",
                        request.getStatus().name(), request.getStatus().name(),
                        "Lỗi hệ thống khi phân tích AI.", result);
                saveHistory(request, actor, "AI_CHUYỂN_PHÂN_CÔNG_THỦ_CÔNG",
                        request.getStatus().name(), request.getStatus().name(),
                        "Chuyển sang Admin phân công thủ công do lỗi hệ thống.");

                notifyAdminsManualFallback(request, result.getFallbackReason());
                analysisCache.put(requestId, result);
                return sanitizeForCaller(result);
            }

            // AI phân tích thành công -> đối chiếu danh mục thực tế
            Category matchedCategory = activeCategories.stream()
                    .filter(c -> c.getName().equalsIgnoreCase(raw.suggestedCategory()))
                    .findFirst()
                    .orElse(request.getCategory());

            result.setSummary(raw.summary());
            result.setSuggestedCategoryId(matchedCategory != null ? matchedCategory.getId() : null);
            result.setSuggestedCategoryName(matchedCategory != null ? matchedCategory.getName() : raw.suggestedCategory());
            result.setSuggestedPriority(raw.suggestedPriority());
            result.setRequiredSpecialty(raw.requiredSpecialty());
            result.setProbableCause(raw.probableCause());
            result.setInitialGuidance(raw.initialGuidance());
            result.setConfidence(raw.confidence());

            // Kiểm tra ngưỡng độ tin cậy
            if (raw.confidence() < properties.getConfidenceThreshold()) {
                result.setAnalysisStatus("LOW_CONFIDENCE");
                result.setAssignmentSource("PENDING_MANUAL");
                result.setFallbackReason(String.format(Locale.US,
                        "Độ tin cậy AI (%.0f%%) thấp hơn ngưỡng cấu hình (%.0f%%).",
                        raw.confidence() * 100, properties.getConfidenceThreshold() * 100));

                saveHistoryWithMetadata(request, actor, "AI_PHÂN_TÍCH_THÀNH_CÔNG",
                        request.getStatus().name(), request.getStatus().name(),
                        String.format(Locale.US, "AI phân tích: Danh mục=%s, Ưu tiên=%s, Độ tin cậy=%.0f%% (chưa đủ ngưỡng tự động).",
                                result.getSuggestedCategoryName(), result.getSuggestedPriority(), raw.confidence() * 100),
                        result);
                saveHistory(request, actor, "AI_CHUYỂN_PHÂN_CÔNG_THỦ_CÔNG",
                        request.getStatus().name(), request.getStatus().name(),
                        result.getFallbackReason());

                notifyAdminsManualFallback(request, result.getFallbackReason());
                analysisCache.put(requestId, result);
                return sanitizeForCaller(result);
            }

            // Cập nhật danh mục & ưu tiên đã xác thực từ AI nếu đủ độ tin cậy
            if (matchedCategory != null) {
                request.setCategory(matchedCategory);
            }
            if (raw.suggestedPriority() != null) {
                try {
                    request.setPriority(Priority.valueOf(raw.suggestedPriority()));
                } catch (IllegalArgumentException ignored) {
                }
            }

            // Chấm điểm và lựa chọn kỹ thuật viên phù hợp
            Long targetCategoryId = matchedCategory != null ? matchedCategory.getId() : null;
            Optional<TechnicianScoreDTO> bestTechOpt = technicianScoringService.selectBestTechnician(targetCategoryId, raw.requiredSpecialty());

            if (bestTechOpt.isEmpty()) {
                result.setAnalysisStatus("NO_TECHNICIAN");
                result.setAssignmentSource("PENDING_MANUAL");
                result.setFallbackReason("Không tìm thấy kỹ thuật viên đang hoạt động còn khả năng tiếp nhận công việc.");

                supportRequestRepository.save(request);
                saveHistoryWithMetadata(request, actor, "AI_PHÂN_TÍCH_THÀNH_CÔNG",
                        request.getStatus().name(), request.getStatus().name(),
                        String.format(Locale.US, "AI phân tích: Danh mục=%s, Ưu tiên=%s, Độ tin cậy=%.0f%%.",
                                result.getSuggestedCategoryName(), result.getSuggestedPriority(), raw.confidence() * 100),
                        result);
                saveHistory(request, actor, "AI_CHUYỂN_PHÂN_CÔNG_THỦ_CÔNG",
                        request.getStatus().name(), request.getStatus().name(),
                        result.getFallbackReason());

                notifyAdminsManualFallback(request, result.getFallbackReason());
                analysisCache.put(requestId, result);
                return sanitizeForCaller(result);
            }

            TechnicianScoreDTO bestTech = bestTechOpt.get();
            User technician = userRepository.findById(bestTech.getTechnicianId())
                    .orElse(null);

            if (technician == null || technician.getStatus() != UserStatus.ACTIVE) {
                result.setAnalysisStatus("NO_TECHNICIAN");
                result.setAssignmentSource("PENDING_MANUAL");
                result.setFallbackReason("Kỹ thuật viên được đề xuất không còn ở trạng thái hoạt động.");

                saveHistoryWithMetadata(request, actor, "AI_CHUYỂN_PHÂN_CÔNG_THỦ_CÔNG",
                        request.getStatus().name(), request.getStatus().name(),
                        result.getFallbackReason(), result);
                notifyAdminsManualFallback(request, result.getFallbackReason());
                analysisCache.put(requestId, result);
                return sanitizeForCaller(result);
            }

            // Thực hiện tự động phân công trong transaction
            result.setAnalysisStatus("SUCCESS");
            result.setAssignmentSource("AI_AUTO");
            result.setRecommendedTechnicianId(technician.getId());
            result.setRecommendedTechnicianName(technician.getFullName());
            result.setMatchScore(bestTech.getTotalScore());

            String oldStatus = request.getStatus().name();
            request.setStatus(RequestStatus.ASSIGNED);
            SupportRequest updated = supportRequestRepository.save(request);

            User assignedByUser = resolveAdminUserForAssignment(actor);
            RequestAssignment assignment = new RequestAssignment();
            assignment.setRequest(updated);
            assignment.setTechnician(technician);
            assignment.setAssignedBy(assignedByUser);
            assignment.setNote(String.format(Locale.US,
                    "%s Phân công tự động bởi AI (Điểm phù hợp: %.1f/100, Độ tin cậy: %.0f%%). Chuyên môn: %s.",
                    AI_AUTO_NOTE_PREFIX, bestTech.getTotalScore(), raw.confidence() * 100, raw.requiredSpecialty()));
            requestAssignmentRepository.save(assignment);

            saveHistory(updated, actor, "AI_PHÂN_TÍCH_THÀNH_CÔNG",
                    oldStatus, oldStatus,
                    String.format(Locale.US, "AI phân tích: Danh mục=%s, Ưu tiên=%s, Chuyên môn=%s, Độ tin cậy=%.0f%%.",
                            result.getSuggestedCategoryName(), result.getSuggestedPriority(), raw.requiredSpecialty(), raw.confidence() * 100));

            saveHistory(updated, actor, "AI_ĐỀ_XUẤT_KỸ_THUẬT_VIÊN",
                    oldStatus, oldStatus,
                    String.format(Locale.US, "Đề xuất KTV %s (%s) — Điểm phù hợp: %.1f/100 (%s).",
                            technician.getFullName(), technician.getUsername(), bestTech.getTotalScore(), bestTech.getScoreBreakdown()));

            saveHistoryWithMetadata(updated, assignedByUser, "AI_TỰ_ĐỘNG_PHÂN_CÔNG",
                    oldStatus, RequestStatus.ASSIGNED.name(),
                    String.format(Locale.US, "Hệ thống Smart Request đã tự động phân công cho KTV %s.", technician.getFullName()),
                    result);

            // Thông báo cho kỹ thuật viên & sinh viên
            sendNotificationSafe(technician.getId(), "Nhiệm vụ mới (AI Smart Assign)",
                    "AI đã tự động phân công yêu cầu " + updated.getRequestCode() + ": " + updated.getTitle(), "ASSIGNMENT");

            if (updated.getRequester() != null) {
                sendNotificationSafe(updated.getRequester().getId(), "Yêu cầu đã được tự động phân công",
                        "Yêu cầu mã " + updated.getRequestCode() + " đã được hệ thống thông minh chuyển tới KTV " + technician.getFullName() + ".", "INFO");
            }

            analysisCache.put(requestId, result);
            return sanitizeForCaller(result);
        } finally {
            lock.unlock();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public SmartAnalysisResultDTO getAnalysisForRequest(Long requestId) {
        SupportRequest request = supportRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Yêu cầu hỗ trợ", "id", requestId));

        Optional<User> currentUser = SecurityUtils.getCurrentUser(userRepository);
        if (currentUser.isPresent() && !SecurityUtils.isAdmin()) {
            Long uid = currentUser.get().getId();
            if (SecurityUtils.isTechnician()) {
                boolean isAssigned = requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(requestId)
                        .map(a -> a.getTechnician() != null && a.getTechnician().getId().equals(uid))
                        .orElse(false);
                if (!isAssigned) {
                    throw new AccessDeniedException("Bạn không có quyền xem phân tích AI của yêu cầu không được phân công.");
                }
            } else if (SecurityUtils.isStudent()) {
                if (request.getRequester() == null || !request.getRequester().getId().equals(uid)) {
                    throw new AccessDeniedException("Bạn không có quyền xem thông tin yêu cầu của người khác.");
                }
            }
        }

        SmartAnalysisResultDTO dto = getOrBuildAnalysis(request);
        return sanitizeForCaller(dto);
    }

    @Override
    @Transactional(readOnly = true)
    public SmartDashboardDTO getSmartDashboard() {
        if (!SecurityUtils.isAdmin()) {
            throw new AccessDeniedException("Chỉ Quản trị viên mới có quyền xem Smart Request Dashboard.");
        }

        List<SupportRequest> allRequests = supportRequestRepository.findAll();
        List<RequestHistory> allHistories = requestHistoryRepository.findAll();
        Map<Long, RequestAssignment> latestAssignments = loadLatestAssignmentsMap();

        Set<Long> analyzedIds = new HashSet<>();
        Set<Long> aiAutoIds = new HashSet<>();
        Set<Long> manualFallbackIds = new HashSet<>();
        Set<Long> aiFailedIds = new HashSet<>();

        for (RequestHistory h : allHistories) {
            if (h.getRequest() == null || h.getRequest().getId() == null) continue;
            Long reqId = h.getRequest().getId();
            String action = h.getAction();
            if ("AI_PHÂN_TÍCH_THÀNH_CÔNG".equals(action) || "AI_PHÂN_TÍCH_THẤT_BẠI".equals(action)) {
                analyzedIds.add(reqId);
            }
            if ("AI_TỰ_ĐỘNG_PHÂN_CÔNG".equals(action)) {
                aiAutoIds.add(reqId);
            }
            if ("AI_CHUYỂN_PHÂN_CÔNG_THỦ_CÔNG".equals(action)) {
                manualFallbackIds.add(reqId);
            }
            if ("AI_PHÂN_TÍCH_THẤT_BẠI".equals(action)) {
                aiFailedIds.add(reqId);
            }
        }

        long adminManualCount = 0;
        for (Map.Entry<Long, RequestAssignment> entry : latestAssignments.entrySet()) {
            RequestAssignment a = entry.getValue();
            if (a.getNote() == null || !a.getNote().startsWith(AI_AUTO_NOTE_PREFIX)) {
                if (!aiAutoIds.contains(entry.getKey())) {
                    adminManualCount++;
                }
            } else {
                aiAutoIds.add(entry.getKey());
            }
        }

        long pendingAssignment = allRequests.stream()
                .filter(r -> r.getStatus() == RequestStatus.PENDING || r.getStatus() == RequestStatus.RECEIVED)
                .count();

        long totalAssigned = aiAutoIds.size() + adminManualCount;
        double autoRate = totalAssigned > 0
                ? Math.round(((double) aiAutoIds.size() / totalAssigned) * 1000.0) / 10.0
                : 0.0;

        SmartDashboardDTO dashboard = new SmartDashboardDTO();
        dashboard.setTotalAnalyzed(analyzedIds.size());
        dashboard.setAiAutoAssigned(aiAutoIds.size());
        dashboard.setManualFallback(manualFallbackIds.size());
        dashboard.setAdminManualAssigned(adminManualCount);
        dashboard.setPendingAssignment(pendingAssignment);
        dashboard.setAiFailed(aiFailedIds.size());
        dashboard.setAutoAssignmentRate(autoRate);
        dashboard.setAiConfigured(properties.isConfigured());
        dashboard.setAiProvider(properties.getProvider());
        dashboard.setAiModel(properties.getModel());
        return dashboard;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TechnicianScoreDTO> getTechnicianScores(Long requestId, Long categoryId, String requiredSpecialty) {
        if (!SecurityUtils.isAdmin()) {
            throw new AccessDeniedException("Chỉ Quản trị viên mới có quyền xem bảng chấm điểm kỹ thuật viên.");
        }
        Long effectiveCategoryId = categoryId;
        if (effectiveCategoryId == null && requestId != null) {
            effectiveCategoryId = supportRequestRepository.findById(requestId)
                    .map(r -> r.getCategory() != null ? r.getCategory().getId() : null)
                    .orElse(null);
        }
        return technicianScoringService.scoreTechnicians(effectiveCategoryId, requiredSpecialty);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, String> getAssignmentSourcesForRequests(List<Long> requestIds) {
        if (requestIds == null || requestIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> result = new HashMap<>();
        List<RequestAssignment> assignments = requestAssignmentRepository.findByRequestIdIn(requestIds);
        Map<Long, RequestAssignment> latestByReq = new HashMap<>();
        for (RequestAssignment a : assignments) {
            if (a.getRequest() != null) {
                Long rId = a.getRequest().getId();
                RequestAssignment ex = latestByReq.get(rId);
                if (ex == null || (a.getId() != null && ex.getId() != null && a.getId() > ex.getId())) {
                    latestByReq.put(rId, a);
                }
            }
        }

        for (Long reqId : requestIds) {
            SmartAnalysisResultDTO cached = analysisCache.get(reqId);
            RequestAssignment latest = latestByReq.get(reqId);
            if (latest != null) {
                boolean isAiAuto = latest.getNote() != null && latest.getNote().startsWith(AI_AUTO_NOTE_PREFIX);
                result.put(reqId, isAiAuto ? "AI_AUTO" : "ADMIN_MANUAL");
            } else if (cached != null && cached.getAssignmentSource() != null) {
                result.put(reqId, cached.getAssignmentSource());
            } else {
                // Reconstruct from history if needed
                List<RequestHistory> histories = requestHistoryRepository.findByRequestIdOrderByCreatedAtDesc(reqId);
                String source = "PENDING_MANUAL";
                for (RequestHistory h : histories) {
                    if ("AI_PHÂN_TÍCH_THẤT_BẠI".equals(h.getAction())) {
                        source = "AI_FAILED";
                        break;
                    }
                    if ("AI_CHUYỂN_PHÂN_CÔNG_THỦ_CÔNG".equals(h.getAction())) {
                        source = "PENDING_MANUAL";
                        break;
                    }
                }
                result.put(reqId, source);
            }
        }
        return result;
    }

    private SmartAnalysisResultDTO getOrBuildAnalysis(SupportRequest request) {
        SmartAnalysisResultDTO cached = analysisCache.get(request.getId());
        SmartAnalysisResultDTO dto = cached != null ? copyDto(cached) : reconstructFromHistory(request);

        // Always sync live assignment source from DB latest assignment
        Optional<RequestAssignment> latestOpt = requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(request.getId());
        if (latestOpt.isPresent()) {
            RequestAssignment latest = latestOpt.get();
            boolean isAiAuto = latest.getNote() != null && latest.getNote().startsWith(AI_AUTO_NOTE_PREFIX);
            dto.setAssignmentSource(isAiAuto ? "AI_AUTO" : "ADMIN_MANUAL");
            if (latest.getTechnician() != null) {
                dto.setRecommendedTechnicianId(latest.getTechnician().getId());
                dto.setRecommendedTechnicianName(latest.getTechnician().getFullName());
            }
        } else if (dto.getAssignmentSource() == null) {
            dto.setAssignmentSource("PENDING_MANUAL");
        }
        return dto;
    }

    private SmartAnalysisResultDTO reconstructFromHistory(SupportRequest request) {
        List<RequestHistory> histories = requestHistoryRepository.findByRequestIdOrderByCreatedAtDesc(request.getId());
        for (RequestHistory h : histories) {
            String note = h.getNote();
            if (note != null && note.contains(SMART_DATA_MARKER)) {
                int idx = note.indexOf(SMART_DATA_MARKER);
                String jsonPart = note.substring(idx + SMART_DATA_MARKER.length()).trim();
                try {
                    SmartAnalysisResultDTO parsed = objectMapper.readValue(jsonPart, SmartAnalysisResultDTO.class);
                    parsed.setRequestId(request.getId());
                    parsed.setRequestCode(request.getRequestCode());
                    analysisCache.put(request.getId(), parsed);
                    return copyDto(parsed);
                } catch (Exception e) {
                    log.debug("Could not parse SMART_AI_DATA from history {}: {}", h.getId(), e.getMessage());
                }
            }
        }

        SmartAnalysisResultDTO fallback = new SmartAnalysisResultDTO();
        fallback.setRequestId(request.getId());
        fallback.setRequestCode(request.getRequestCode());
        fallback.setAnalysisStatus("NOT_ANALYZED");
        fallback.setAssignmentSource("PENDING_MANUAL");
        return fallback;
    }

    private SmartAnalysisResultDTO sanitizeForCaller(SmartAnalysisResultDTO source) {
        if (SecurityUtils.isAdmin() || SecurityUtils.isTechnician()) {
            return source;
        }
        // Student view: hide sensitive internal AI errors and scoring details
        SmartAnalysisResultDTO safe = copyDto(source);
        safe.setMatchScore(null);
        safe.setProbableCause(null);
        safe.setInitialGuidance(null);
        if ("AI_FAILED".equals(safe.getAssignmentSource()) || "NOT_CONFIGURED".equals(safe.getAnalysisStatus())
                || "TIMEOUT".equals(safe.getAnalysisStatus()) || "CONNECTION_ERROR".equals(safe.getAnalysisStatus())
                || "HTTP_ERROR".equals(safe.getAnalysisStatus()) || "INVALID_RESPONSE".equals(safe.getAnalysisStatus())
                || "FAILED".equals(safe.getAnalysisStatus())) {
            safe.setFallbackReason("Yêu cầu đã được ghi nhận và chuyển tới Quản trị viên để điều phối kỹ thuật viên.");
        }
        return safe;
    }

    private SmartAnalysisResultDTO copyDto(SmartAnalysisResultDTO s) {
        SmartAnalysisResultDTO d = new SmartAnalysisResultDTO();
        d.setRequestId(s.getRequestId());
        d.setRequestCode(s.getRequestCode());
        d.setSummary(s.getSummary());
        d.setSuggestedCategoryId(s.getSuggestedCategoryId());
        d.setSuggestedCategoryName(s.getSuggestedCategoryName());
        d.setSuggestedPriority(s.getSuggestedPriority());
        d.setRequiredSpecialty(s.getRequiredSpecialty());
        d.setProbableCause(s.getProbableCause());
        d.setInitialGuidance(s.getInitialGuidance());
        d.setConfidence(s.getConfidence());
        d.setAnalysisStatus(s.getAnalysisStatus());
        d.setAssignmentSource(s.getAssignmentSource());
        d.setRecommendedTechnicianId(s.getRecommendedTechnicianId());
        d.setRecommendedTechnicianName(s.getRecommendedTechnicianName());
        d.setMatchScore(s.getMatchScore());
        d.setFallbackReason(s.getFallbackReason());
        d.setProvider(s.getProvider());
        d.setModel(s.getModel());
        d.setAnalyzedAt(s.getAnalyzedAt());
        return d;
    }

    private User resolveSystemOrAdminActor(User fallbackUser) {
        return userRepository.findAll().stream()
                .filter(u -> u.getStatus() == UserStatus.ACTIVE && u.getRoles() != null && u.getRoles().stream()
                        .anyMatch(r -> r.getName() == RoleName.ROLE_ADMIN))
                .findFirst()
                .orElse(fallbackUser);
    }

    private User resolveAdminUserForAssignment(User fallbackUser) {
        return resolveSystemOrAdminActor(fallbackUser);
    }

    private Map<Long, RequestAssignment> loadLatestAssignmentsMap() {
        Map<Long, RequestAssignment> map = new HashMap<>();
        for (RequestAssignment a : requestAssignmentRepository.findAll()) {
            if (a.getRequest() != null && a.getRequest().getId() != null) {
                Long reqId = a.getRequest().getId();
                RequestAssignment existing = map.get(reqId);
                if (existing == null || (a.getId() != null && existing.getId() != null && a.getId() > existing.getId())) {
                    map.put(reqId, a);
                }
            }
        }
        return map;
    }

    private void saveHistory(SupportRequest request, User user, String action,
                             String oldStatus, String newStatus, String note) {
        if (user == null) return;
        RequestHistory history = new RequestHistory();
        history.setRequest(request);
        history.setUser(user);
        history.setAction(action);
        history.setOldStatus(oldStatus);
        history.setNewStatus(newStatus);
        history.setNote(note);
        requestHistoryRepository.save(history);
    }

    private void saveHistoryWithMetadata(SupportRequest request, User user, String action,
                                         String oldStatus, String newStatus, String humanNote,
                                         SmartAnalysisResultDTO metadata) {
        String fullNote = humanNote;
        try {
            String json = objectMapper.writeValueAsString(metadata);
            fullNote = humanNote + "\n" + SMART_DATA_MARKER + " " + json;
        } catch (Exception ignored) {
        }
        saveHistory(request, user, action, oldStatus, newStatus, fullNote);
    }

    private void notifyAdminsManualFallback(SupportRequest request, String reason) {
        List<User> admins = userRepository.findAll().stream()
                .filter(u -> u.getStatus() == UserStatus.ACTIVE && u.getRoles() != null && u.getRoles().stream()
                        .anyMatch(r -> r.getName() == RoleName.ROLE_ADMIN))
                .collect(Collectors.toList());

        for (User admin : admins) {
            sendNotificationSafe(admin.getId(),
                    "Yêu cầu cần phân công thủ công",
                    "Yêu cầu " + request.getRequestCode() + " (" + request.getTitle() + ") cần Admin phân công thủ công. Lý do: " + reason,
                    "WARNING");
        }
    }

    private void sendNotificationSafe(Long userId, String title, String content, String type) {
        if (userId == null) return;
        try {
            notificationService.createNotification(userId, title, content, type);
        } catch (Exception e) {
            log.warn("Không thể gửi thông báo cho userId {}: {}", userId, e.getMessage());
        }
    }
}
