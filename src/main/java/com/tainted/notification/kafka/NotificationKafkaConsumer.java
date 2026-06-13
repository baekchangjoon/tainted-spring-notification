package com.tainted.notification.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tainted.notification.event.CommentCreatedEvent;
import com.tainted.notification.event.GraphUpdatedEvent;
import com.tainted.notification.service.NotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * graph.updated 와 comment.created 토픽을 소비한다.
 * 아웃바운드 REST 호출 없음 — 수신 페이로드에서 대상 userId 를 직접 추출.
 */
@Component
public class NotificationKafkaConsumer {

    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    public NotificationKafkaConsumer(NotificationService notificationService,
                                     ObjectMapper objectMapper) {
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "graph.updated", groupId = "${spring.kafka.consumer.group-id}")
    public void onGraphUpdated(String message) {
        try {
            GraphUpdatedEvent event = objectMapper.readValue(message, GraphUpdatedEvent.class);
            if (event.eventId() == null || event.userId() == null) {
                return; // 필수 필드 결측 — 무시
            }
            notificationService.save(event.userId(), "GRAPH_UPDATED", message, event.eventId());
        } catch (Exception e) {
            // 파싱 실패 시 소비 위치는 전진(재처리 루프 방지). 기본 로깅.
            System.err.println("[NotificationKafkaConsumer] graph.updated parse error: " + e.getMessage());
        }
    }

    @KafkaListener(topics = "comment.created", groupId = "${spring.kafka.consumer.group-id}")
    public void onCommentCreated(String message) {
        try {
            CommentCreatedEvent event = objectMapper.readValue(message, CommentCreatedEvent.class);
            if (event.eventId() == null || event.postAuthorUserId() == null) {
                return; // 필수 필드 결측 — 무시
            }
            notificationService.save(event.postAuthorUserId(), "NEW_COMMENT", message, event.eventId());
        } catch (Exception e) {
            System.err.println("[NotificationKafkaConsumer] comment.created parse error: " + e.getMessage());
        }
    }
}
