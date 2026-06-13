package com.tainted.notification.domain;

import java.time.Instant;

/**
 * 알림 도메인 객체. Redis 리스트에 JSON으로 직렬화·저장된다.
 *
 * @param id        알림 고유 식별자(UuidIdGenerator 생성)
 * @param userId    알림 수신 대상 사용자 id
 * @param type      알림 종류: "GRAPH_UPDATED" | "NEW_COMMENT"
 * @param payload   원본 이벤트 페이로드(JSON 문자열)
 * @param dedupKey  중복제거 키: type + ":" + eventId
 * @param createdAt 알림 생성 시각(UTC)
 */
public record Notification(
        String id,
        String userId,
        String type,
        String payload,
        String dedupKey,
        Instant createdAt
) {}
