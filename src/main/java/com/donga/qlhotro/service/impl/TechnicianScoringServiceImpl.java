package com.donga.qlhotro.service.impl;

import com.donga.qlhotro.config.SmartAiProperties;
import com.donga.qlhotro.dto.TechnicianScoreDTO;
import com.donga.qlhotro.entity.Feedback;
import com.donga.qlhotro.entity.RequestAssignment;
import com.donga.qlhotro.entity.SupportRequest;
import com.donga.qlhotro.entity.User;
import com.donga.qlhotro.enums.RequestStatus;
import com.donga.qlhotro.enums.RoleName;
import com.donga.qlhotro.enums.UserStatus;
import com.donga.qlhotro.repository.FeedbackRepository;
import com.donga.qlhotro.repository.RequestAssignmentRepository;
import com.donga.qlhotro.repository.UserRepository;
import com.donga.qlhotro.service.TechnicianScoringService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class TechnicianScoringServiceImpl implements TechnicianScoringService {

    private final UserRepository userRepository;
    private final RequestAssignmentRepository requestAssignmentRepository;
    private final FeedbackRepository feedbackRepository;
    private final SmartAiProperties properties;

    public TechnicianScoringServiceImpl(UserRepository userRepository,
                                        RequestAssignmentRepository requestAssignmentRepository,
                                        FeedbackRepository feedbackRepository,
                                        SmartAiProperties properties) {
        this.userRepository = userRepository;
        this.requestAssignmentRepository = requestAssignmentRepository;
        this.feedbackRepository = feedbackRepository;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TechnicianScoreDTO> scoreTechnicians(Long categoryId, String requiredSpecialty) {
        List<User> technicians = userRepository.findAll().stream()
                .filter(u -> u.getRoles() != null && u.getRoles().stream()
                        .anyMatch(r -> r.getName() == RoleName.ROLE_TECHNICIAN))
                .collect(Collectors.toList());

        if (technicians.isEmpty()) {
            return Collections.emptyList();
        }

        // Preload latest assignment per request to avoid N+1 and identify active workload accurately
        List<RequestAssignment> allAssignments = requestAssignmentRepository.findAll();
        Map<Long, RequestAssignment> latestAssignmentByRequest = new HashMap<>();
        for (RequestAssignment a : allAssignments) {
            if (a.getRequest() != null && a.getRequest().getId() != null) {
                Long reqId = a.getRequest().getId();
                RequestAssignment existing = latestAssignmentByRequest.get(reqId);
                if (existing == null || (a.getId() != null && existing.getId() != null && a.getId() > existing.getId())) {
                    latestAssignmentByRequest.put(reqId, a);
                }
            }
        }

        // Map requestId -> rating from feedbacks
        Map<Long, Integer> ratingByRequestId = new HashMap<>();
        for (Feedback f : feedbackRepository.findAll()) {
            if (f.getRequest() != null && f.getRequest().getId() != null && f.getRating() != null) {
                ratingByRequestId.put(f.getRequest().getId(), f.getRating());
            }
        }

        int maxWorkload = Math.max(properties.getMaxActiveWorkload(), 1);
        List<TechnicianScoreDTO> results = new ArrayList<>();

        for (User tech : technicians) {
            TechnicianScoreDTO dto = new TechnicianScoreDTO();
            dto.setTechnicianId(tech.getId());
            dto.setUsername(tech.getUsername());
            dto.setFullName(tech.getFullName());
            dto.setEmployeeCode(tech.getEmployeeCode());
            dto.setMaxWorkload(maxWorkload);

            // Check active status
            if (tech.getStatus() != UserStatus.ACTIVE) {
                dto.setEligible(false);
                dto.setIneligibleReason("Tài khoản kỹ thuật viên đang ở trạng thái " + tech.getStatus().name());
                dto.setTotalScore(0);
                results.add(dto);
                continue;
            }

            // Compute active workload (current latest assignments on open requests)
            int activeWorkload = 0;
            for (RequestAssignment latest : latestAssignmentByRequest.values()) {
                if (latest.getTechnician() != null && tech.getId().equals(latest.getTechnician().getId())) {
                    SupportRequest req = latest.getRequest();
                    if (req != null && isActiveWorkStatus(req.getStatus())) {
                        activeWorkload++;
                    }
                }
            }
            dto.setActiveWorkload(activeWorkload);

            // Compute historical category match, completed count, and average rating
            int categoryMatchCount = 0;
            int completedCount = 0;
            int ratingSum = 0;
            int ratingCount = 0;

            for (RequestAssignment a : allAssignments) {
                if (a.getTechnician() == null || !tech.getId().equals(a.getTechnician().getId())) {
                    continue;
                }
                SupportRequest req = a.getRequest();
                if (req == null) continue;

                if (categoryId != null && req.getCategory() != null && categoryId.equals(req.getCategory().getId())) {
                    categoryMatchCount++;
                }
                if (req.getStatus() == RequestStatus.COMPLETED) {
                    completedCount++;
                    Integer rating = ratingByRequestId.get(req.getId());
                    if (rating != null) {
                        ratingSum += rating;
                        ratingCount++;
                    }
                }
            }

            dto.setCategoryMatchCount(categoryMatchCount);
            dto.setCompletedCount(completedCount);
            Double avgRating = ratingCount > 0 ? Math.round(((double) ratingSum / ratingCount) * 10.0) / 10.0 : null;
            dto.setAverageRating(avgRating);

            if (activeWorkload >= maxWorkload) {
                dto.setEligible(false);
                dto.setIneligibleReason("Đã đạt giới hạn khối lượng công việc (" + activeWorkload + "/" + maxWorkload + ")");
                dto.setTotalScore(0);
                results.add(dto);
                continue;
            }

            // Scoring components (0 - 100):
            // 1. Base availability (30 pts)
            double baseScore = 30.0;
            // 2. Workload balance (up to 35 pts)
            double workloadScore = 35.0 * (1.0 - ((double) activeWorkload / maxWorkload));
            // 3. Category/specialty experience (up to 25 pts; 10 pts neutral if no history)
            double specialtyScore = categoryMatchCount > 0
                    ? Math.min(25.0, 10.0 + categoryMatchCount * 3.0)
                    : 10.0;
            // 4. Performance/rating (up to 10 pts; 5 pts neutral if no ratings yet)
            double performanceScore = avgRating != null
                    ? (avgRating / 5.0) * 10.0
                    : (completedCount > 0 ? Math.min(10.0, 5.0 + completedCount * 0.5) : 5.0);

            double total = Math.round((baseScore + workloadScore + specialtyScore + performanceScore) * 10.0) / 10.0;
            dto.setEligible(true);
            dto.setTotalScore(total);
            dto.setScoreBreakdown(String.format(Locale.US,
                    "Sẵn sàng: %.0f + Tải(%d/%d): %.1f + Chuyên môn(%d): %.1f + Hiệu suất: %.1f",
                    baseScore, activeWorkload, maxWorkload, workloadScore, categoryMatchCount, specialtyScore, performanceScore));
            results.add(dto);
        }

        // Deterministic sort: eligible first, higher score, lower workload, lower technicianId
        results.sort(Comparator
                .comparing(TechnicianScoreDTO::isEligible).reversed()
                .thenComparing(Comparator.comparingDouble(TechnicianScoreDTO::getTotalScore).reversed())
                .thenComparingInt(TechnicianScoreDTO::getActiveWorkload)
                .thenComparingLong(TechnicianScoreDTO::getTechnicianId));

        return results;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TechnicianScoreDTO> selectBestTechnician(Long categoryId, String requiredSpecialty) {
        return scoreTechnicians(categoryId, requiredSpecialty).stream()
                .filter(TechnicianScoreDTO::isEligible)
                .findFirst();
    }

    private boolean isActiveWorkStatus(RequestStatus status) {
        return status == RequestStatus.ASSIGNED
                || status == RequestStatus.IN_PROGRESS
                || status == RequestStatus.WAITING_INFO;
    }
}
