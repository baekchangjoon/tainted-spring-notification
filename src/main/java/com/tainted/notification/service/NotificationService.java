package com.tainted.notification.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tainted.notification.domain.Notification;
import com.tainted.notification.id.IdGenerator;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 알림 저장 + 중복제거 + 조회.
 *
 * Redis 키 규약:
 *   notif:<userId>   — 사용자별 알림 JSON 목록(Redis List, LPUSH → LRANGE 최신 순)
 *   notif:dedup      — 처리된 dedupKey SET (중복제거용)
 */
@Service
public class NotificationService {

    static final String LIST_PREFIX = "notif:";
    static final String DEDUP_KEY   = "notif:dedup";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public NotificationService(StringRedisTemplate redis,
                               ObjectMapper objectMapper,
                               IdGenerator idGenerator,
                               Clock clock) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /**
     * 알림을 저장한다. dedupKey 가 이미 존재하면 저장하지 않는다(멱등).
     *
     * @param userId   알림 수신 대상
     * @param type     알림 종류 ("GRAPH_UPDATED" | "NEW_COMMENT")
     * @param payload  원본 이벤트를 직렬화한 JSON 문자열
     * @param eventId  이벤트 고유 식별자(dedup 키 구성에 사용)
     */
    public void save(String userId, String type, String payload, String eventId) {
        String dedupKey = type + ":" + eventId;

        // SET에 dedupKey 추가 시도 — 이미 존재하면 0 반환 → 중복 스킵
        Long added = redis.opsForSet().add(DEDUP_KEY, dedupKey);
        if (added == null || added == 0L) {
            return; // 중복 이벤트
        }

        Notification notification = new Notification(
                idGenerator.newId(),
                userId,
                type,
                payload,
                dedupKey,
                Instant.now(clock)
        );

        try {
            String json = objectMapper.writeValueAsString(notification);
            // LPUSH: 최신 알림이 리스트 앞에 오도록
            redis.opsForList().leftPush(LIST_PREFIX + userId, json);
        } catch (JsonProcessingException e) {
            // JSON 직렬화 실패 시 dedup SET에서 키 제거(재시도 허용)
            redis.opsForSet().remove(DEDUP_KEY, dedupKey);
            throw new RuntimeException("Notification serialization failed", e);
        }
    }

    /**
     * 사용자의 알림 목록을 최신 순으로 반환한다.
     *
     * @param userId 조회 대상 사용자 id
     * @return 알림 리스트(비어 있을 수 있음)
     */
    public List<Notification> findByUserId(String userId) {
        List<String> jsonList = redis.opsForList().range(LIST_PREFIX + userId, 0, -1);
        if (jsonList == null || jsonList.isEmpty()) {
            return Collections.emptyList();
        }
        List<Notification> result = new ArrayList<>(jsonList.size());
        for (String json : jsonList) {
            try {
                result.add(objectMapper.readValue(json, Notification.class));
            } catch (JsonProcessingException e) {
                // 역직렬화 실패한 항목은 로그만 남기고 건너뜀(서비스 내성 유지)
                // Spring Boot 기본 로깅 사용 — 추가 라이브러리 없음
                System.err.println("[NotificationService] skip malformed json: " + e.getMessage());
            }
        }
        return result;
    }
}
