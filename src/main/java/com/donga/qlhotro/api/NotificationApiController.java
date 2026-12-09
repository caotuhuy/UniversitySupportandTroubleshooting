package com.donga.qlhotro.api;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.donga.qlhotro.dto.ApiResponse;
import com.donga.qlhotro.dto.NotificationResponseDTO;
import com.donga.qlhotro.entity.Notification;
import com.donga.qlhotro.entity.User;
import com.donga.qlhotro.enums.UserStatus;
import com.donga.qlhotro.exception.ResourceNotFoundException;
import com.donga.qlhotro.repository.NotificationRepository;
import com.donga.qlhotro.repository.UserRepository;
import com.donga.qlhotro.security.SecurityUtils;
import com.donga.qlhotro.service.NotificationService;

@RestController
@RequestMapping("/api/notifications")
public class NotificationApiController {

    private final NotificationService notificationService;
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    public NotificationApiController(NotificationService notificationService,
                                     NotificationRepository notificationRepository,
                                     UserRepository userRepository) {
        this.notificationService = notificationService;
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<ApiResponse<List<NotificationResponseDTO>>> getByUser(@PathVariable Long userId) {
        User currentUser = SecurityUtils.getCurrentUserOrThrow(userRepository);
        if (!SecurityUtils.isAdmin() && !currentUser.getId().equals(userId)) {
            userId = currentUser.getId();
        }
        List<NotificationResponseDTO> notifications = notificationService.getNotificationsByUser(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thông báo thành công.", notifications));
    }

    @PutMapping("/{id}/read")
    public ResponseEntity<ApiResponse<NotificationResponseDTO>> markAsRead(@PathVariable Long id) {
        User currentUser = SecurityUtils.getCurrentUserOrThrow(userRepository);
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Thông báo", "id", id));
        if (!SecurityUtils.isAdmin() && (notification.getUser() == null || !notification.getUser().getId().equals(currentUser.getId()))) {
            throw new AccessDeniedException("Bạn không có quyền thao tác trên thông báo này.");
        }
        NotificationResponseDTO result = notificationService.markAsRead(id);
        return ResponseEntity.ok(ApiResponse.success("Đánh dấu thông báo đã đọc thành công.", result));
    }

    @PutMapping("/user/{userId}/read-all")
    public ResponseEntity<ApiResponse<Integer>> markAllAsReadByUser(@PathVariable Long userId) {
        User currentUser = SecurityUtils.getCurrentUserOrThrow(userRepository);
        if (!SecurityUtils.isAdmin() && !currentUser.getId().equals(userId)) {
            throw new AccessDeniedException("Bạn không có quyền thao tác trên thông báo của người dùng khác.");
        }
        int updated = notificationService.markAllAsRead(userId);
        return ResponseEntity.ok(ApiResponse.success("Đã đánh dấu tất cả thông báo là đã đọc.", updated));
    }

    @PutMapping("/read-all")
    public ResponseEntity<ApiResponse<Integer>> markAllAsReadCurrentUser() {
        User currentUser = SecurityUtils.getCurrentUserOrThrow(userRepository);
        int updated = notificationService.markAllAsRead(currentUser.getId());
        return ResponseEntity.ok(ApiResponse.success("Đã đánh dấu tất cả thông báo là đã đọc.", updated));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteNotification(@PathVariable Long id) {
        User currentUser = SecurityUtils.getCurrentUserOrThrow(userRepository);
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Thông báo", "id", id));
        if (!SecurityUtils.isAdmin() && (notification.getUser() == null || !notification.getUser().getId().equals(currentUser.getId()))) {
            throw new AccessDeniedException("Bạn không có quyền xóa thông báo này.");
        }
        notificationService.deleteNotification(id);
        return ResponseEntity.ok(ApiResponse.success("Xóa thông báo thành công.", null));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<Object>> createNotification(@RequestBody Map<String, Object> body) {
        if (body == null || body.get("title") == null || body.get("content") == null) {
            throw new IllegalArgumentException("Tiêu đề và nội dung thông báo không được để trống.");
        }
        String title = body.get("title").toString();
        String content = body.get("content").toString();
        String type = body.getOrDefault("type", "SYSTEM").toString();

        Object userIdObj = body.get("userId");
        if (userIdObj == null || "ALL".equalsIgnoreCase(userIdObj.toString())) {
            List<User> activeUsers = userRepository.findAll().stream()
                    .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                    .toList();
            int count = 0;
            for (User u : activeUsers) {
                notificationService.createNotification(u.getId(), title, content, type);
                count++;
            }
            return ResponseEntity.ok(ApiResponse.success("Đã gửi thông báo đến " + count + " tài khoản đang hoạt động.", count));
        }

        Long userId = Long.valueOf(userIdObj.toString());
        NotificationResponseDTO created = notificationService.createNotification(userId, title, content, type);
        return ResponseEntity.ok(ApiResponse.success("Tạo thông báo thành công.", created));
    }
}
