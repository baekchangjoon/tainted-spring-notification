package com.tainted.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * comment.created 이벤트 페이로드.
 * 발행자(community-service)의 필드 정의를 이 서비스가 독립적으로 복제 보유.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CommentCreatedEvent(
        String eventId,
        String postId,
        String commentId,
        String postAuthorUserId,
        String role,
        String occurredAt
) {}
