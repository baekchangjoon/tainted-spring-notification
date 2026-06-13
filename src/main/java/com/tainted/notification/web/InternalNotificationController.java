package com.tainted.notification.web;

import com.tainted.notification.domain.Notification;
import com.tainted.notification.service.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 사용자별 알림 조회 — 블랙박스 테스트 및 내부 서비스 조회 전용.
 * 최신 알림이 리스트 앞에 온다(LPUSH 순서).
 */
@RestController
@RequestMapping("/internal/notifications")
public class InternalNotificationController {

    private final NotificationService notificationService;

    public InternalNotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/{userId}")
    public List<Notification> getNotifications(@PathVariable String userId) {
        return notificationService.findByUserId(userId);
    }
}
