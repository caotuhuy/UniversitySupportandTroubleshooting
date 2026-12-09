package com.donga.qlhotro.repository;

import com.donga.qlhotro.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findByUserId(Long userId);
    List<Notification> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Notification> findByUserIdAndIsReadFalse(Long userId);
    boolean existsByUserIdAndTitleAndTypeAndCreatedAtAfter(Long userId, String title, String type, LocalDateTime after);
}
