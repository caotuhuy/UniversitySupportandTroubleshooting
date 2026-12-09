package com.donga.qlhotro.service.impl;

import com.donga.qlhotro.entity.RequestAssignment;
import com.donga.qlhotro.entity.SlaConfig;
import com.donga.qlhotro.entity.SupportRequest;
import com.donga.qlhotro.entity.User;
import com.donga.qlhotro.enums.Priority;
import com.donga.qlhotro.enums.RequestStatus;
import com.donga.qlhotro.enums.RoleName;
import com.donga.qlhotro.enums.SlaStatus;
import com.donga.qlhotro.enums.UserStatus;
import com.donga.qlhotro.repository.NotificationRepository;
import com.donga.qlhotro.repository.RequestAssignmentRepository;
import com.donga.qlhotro.repository.SlaConfigRepository;
import com.donga.qlhotro.repository.SupportRequestRepository;
import com.donga.qlhotro.repository.UserRepository;
import com.donga.qlhotro.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Automated SLA monitor that checks open requests for approaching deadlines,
 * overdue breaches, and stale unassigned/unreceived requests.
 * Deduplicates notifications within a 12-hour window using the existing notifications table.
 */
@Service
public class SlaMonitorService {

    private static final Logger log = LoggerFactory.getLogger(SlaMonitorService.class);
    private static final int DEDUP_HOURS = 12;

    private final SupportRequestRepository supportRequestRepository;
    private final SlaConfigRepository slaConfigRepository;
    private final RequestAssignmentRepository requestAssignmentRepository;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationService notificationService;

    public SlaMonitorService(SupportRequestRepository supportRequestRepository,
                             SlaConfigRepository slaConfigRepository,
                             RequestAssignmentRepository requestAssignmentRepository,
                             UserRepository userRepository,
                             NotificationRepository notificationRepository,
                             NotificationService notificationService) {
        this.supportRequestRepository = supportRequestRepository;
        this.slaConfigRepository = slaConfigRepository;
        this.requestAssignmentRepository = requestAssignmentRepository;
        this.userRepository = userRepository;
        this.notificationRepository = notificationRepository;
        this.notificationService = notificationService;
    }

    @Scheduled(fixedDelayString = "${app.sla.monitor-interval-ms:300000}")
    @Transactional
    public void monitorSlaDeadlines() {
        List<SupportRequest> openRequests = supportRequestRepository.findByStatusNotIn(
                EnumSet.of(RequestStatus.COMPLETED, RequestStatus.REJECTED, RequestStatus.CANCELLED));
        if (openRequests.isEmpty()) {
            return;
        }

        Map<Priority, SlaConfig> slaMap = slaConfigRepository.findAll().stream()
                .filter(s -> s.getStatus() == SlaStatus.ACTIVE)
                .collect(Collectors.toMap(SlaConfig::getPriority, s -> s, (a, b) -> a));

        List<User> activeAdmins = userRepository.findAll().stream()
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .filter(u -> u.getRoles() != null && u.getRoles().stream()
                        .anyMatch(r -> r.getName() == RoleName.ROLE_ADMIN))
                .toList();

        LocalDateTime now = LocalDateTime.now();
        int alertsSent = 0;

        for (SupportRequest req : openRequests) {
            try {
                if (req.getCreatedAt() == null) continue;
                Priority prio = req.getPriority() != null ? req.getPriority() : Priority.MEDIUM;
                SlaConfig sla = slaMap.get(prio);
                int responseHours = (sla != null && sla.getResponseTime() != null) ? sla.getResponseTime() : 4;
                int resolutionHours = (sla != null && sla.getResolutionTime() != null) ? sla.getResolutionTime() : 24;
                int warningHours = (sla != null && sla.getWarningTime() != null) ? sla.getWarningTime() : 2;

                LocalDateTime responseDeadline = req.getCreatedAt().plusHours(responseHours);
                LocalDateTime resolutionDeadline = req.getCreatedAt().plusHours(resolutionHours);
                LocalDateTime warningThreshold = resolutionDeadline.minusHours(warningHours);

                // 1. Stale PENDING or RECEIVED past response_time
                if ((req.getStatus() == RequestStatus.PENDING || req.getStatus() == RequestStatus.RECEIVED)
                        && now.isAfter(responseDeadline)) {
                    String title = "[SLA-UNASSIGNED] #" + req.getRequestCode();
                    String content = "Yêu cầu " + req.getRequestCode() + " (" + req.getTitle()
                            + ") đang ở trạng thái " + req.getStatus().name() + " quá thời gian phản hồi (" + responseHours + "h).";
                    for (User admin : activeAdmins) {
                        if (sendIfNotRecent(admin.getId(), title, content, "WARNING", now)) {
                            alertsSent++;
                        }
                    }
                }

                // 2. Overdue resolution deadline
                if (now.isAfter(resolutionDeadline)) {
                    String title = "[SLA-OVERDUE] #" + req.getRequestCode();
                    String content = "Yêu cầu " + req.getRequestCode() + " (" + req.getTitle()
                            + ") đã quá hạn xử lý SLA (" + resolutionHours + "h).";
                    alertsSent += notifyAdminAndCurrentTech(req.getId(), activeAdmins, title, content, "DANGER", now);
                } else if (now.isAfter(warningThreshold)) {
                    // 3. Approaching resolution deadline
                    String title = "[SLA-WARN] #" + req.getRequestCode();
                    String content = "Yêu cầu " + req.getRequestCode() + " (" + req.getTitle()
                            + ") sắp hết hạn SLA (còn dưới " + warningHours + "h).";
                    alertsSent += notifyAdminAndCurrentTech(req.getId(), activeAdmins, title, content, "WARNING", now);
                }
            } catch (Exception ex) {
                log.warn("Lỗi kiểm tra SLA cho request id {}: {}", req.getId(), ex.getMessage());
            }
        }

        if (alertsSent > 0) {
            log.info("SLA Monitor đã gửi {} cảnh báo mới.", alertsSent);
        }
    }

    private int notifyAdminAndCurrentTech(Long requestId, List<User> admins,
                                          String title, String content, String type, LocalDateTime now) {
        int sent = 0;
        for (User admin : admins) {
            if (sendIfNotRecent(admin.getId(), title, content, type, now)) {
                sent++;
            }
        }
        Optional<RequestAssignment> latestOpt = requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(requestId);
        if (latestOpt.isPresent() && latestOpt.get().getTechnician() != null) {
            Long techId = latestOpt.get().getTechnician().getId();
            if (sendIfNotRecent(techId, title, content, type, now)) {
                sent++;
            }
        }
        return sent;
    }

    private boolean sendIfNotRecent(Long userId, String title, String content, String type, LocalDateTime now) {
        LocalDateTime cutoff = now.minusHours(DEDUP_HOURS);
        boolean alreadySent = notificationRepository
                .existsByUserIdAndTitleAndTypeAndCreatedAtAfter(userId, title, type, cutoff);
        if (alreadySent) {
            return false;
        }
        notificationService.createNotification(userId, title, content, type);
        return true;
    }
}
