package com.tainted.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * graph.updated 이벤트 페이로드.
 * 발행자(mindgraph-service)의 필드 정의를 이 서비스가 독립적으로 복제 보유.
 * 모르는 필드는 무시(FAIL_ON_UNKNOWN_PROPERTIES=false).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GraphUpdatedEvent(
        String eventId,
        String userId,
        String diaryId,
        Integer nodeCount,
        String occurredAt
) {}
