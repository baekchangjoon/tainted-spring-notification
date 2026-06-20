package com.tainted.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.tainted.notification.domain.Notification;
import com.tainted.notification.id.IdGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * NotificationService 순수 단위 테스트 — RedisTemplate / IdGenerator / Clock 를 Mockito 로 대체.
 * save() 의 dedup·직렬화·예외 경로와 findByUserId() 의 정상·빈·malformed 경로를 모두 검증한다.
 */
@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    StringRedisTemplate redis;
    @Mock
    SetOperations<String, String> setOps;
    @Mock
    ListOperations<String, String> listOps;
    @Mock
    IdGenerator idGenerator;

    ObjectMapper objectMapper;
    Clock fixedClock;
    NotificationService service;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        fixedClock = Clock.fixed(Instant.parse("2026-06-13T10:00:00Z"), ZoneOffset.UTC);
        service = new NotificationService(redis, objectMapper, idGenerator, fixedClock);
    }

    @Test
    void save_firstTime_pushesNotificationJsonToUserList() throws Exception {
        when(redis.opsForSet()).thenReturn(setOps);
        when(redis.opsForList()).thenReturn(listOps);
        when(setOps.add(eq("notif:dedup"), eq("GRAPH_UPDATED:evt-1"))).thenReturn(1L);
        when(idGenerator.newId()).thenReturn("id-123");

        service.save("u1", "GRAPH_UPDATED", "{\"raw\":true}", "evt-1");

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(listOps).leftPush(eq("notif:u1"), jsonCaptor.capture());

        Notification stored = objectMapper.readValue(jsonCaptor.getValue(), Notification.class);
        assertThat(stored.id()).isEqualTo("id-123");
        assertThat(stored.userId()).isEqualTo("u1");
        assertThat(stored.type()).isEqualTo("GRAPH_UPDATED");
        assertThat(stored.payload()).isEqualTo("{\"raw\":true}");
        assertThat(stored.dedupKey()).isEqualTo("GRAPH_UPDATED:evt-1");
        assertThat(stored.createdAt()).isEqualTo(Instant.parse("2026-06-13T10:00:00Z"));
    }

    @Test
    void save_duplicateEvent_returns0_skipsPush() {
        when(redis.opsForSet()).thenReturn(setOps);
        when(setOps.add(anyString(), anyString())).thenReturn(0L); // 이미 존재

        service.save("u1", "NEW_COMMENT", "{}", "dup-evt");

        verify(redis, never()).opsForList();
        verify(idGenerator, never()).newId();
    }

    @Test
    void save_setAddReturnsNull_treatedAsDuplicate_skipsPush() {
        when(redis.opsForSet()).thenReturn(setOps);
        when(setOps.add(anyString(), anyString())).thenReturn(null);

        service.save("u1", "NEW_COMMENT", "{}", "null-evt");

        verify(redis, never()).opsForList();
        verifyNoInteractions(idGenerator);
    }

    @Test
    void save_serializationFailure_removesDedupKey_andThrows() {
        // writeValueAsString 가 실패하도록 throwing ObjectMapper 사용
        ObjectMapper throwingMapper = mock(ObjectMapper.class);
        NotificationService svc = new NotificationService(redis, throwingMapper, idGenerator, fixedClock);

        when(redis.opsForSet()).thenReturn(setOps);
        when(setOps.add(anyString(), anyString())).thenReturn(1L);
        when(idGenerator.newId()).thenReturn("id-x");
        try {
            when(throwingMapper.writeValueAsString(any()))
                    .thenThrow(new com.fasterxml.jackson.core.JsonProcessingException("boom") {});
        } catch (Exception ignored) {
        }

        assertThatThrownBy(() -> svc.save("u2", "GRAPH_UPDATED", "{}", "evt-fail"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("serialization failed");

        // dedup 키 롤백(재시도 허용)
        verify(setOps).remove("notif:dedup", "GRAPH_UPDATED:evt-fail");
        verify(redis, never()).opsForList();
    }

    @Test
    void findByUserId_returnsParsedNotificationsNewestFirst() throws Exception {
        when(redis.opsForList()).thenReturn(listOps);
        Notification n1 = new Notification("a", "u3", "GRAPH_UPDATED", "{}", "k1",
                Instant.parse("2026-06-13T10:00:00Z"));
        Notification n2 = new Notification("b", "u3", "NEW_COMMENT", "{}", "k2",
                Instant.parse("2026-06-13T10:01:00Z"));
        when(listOps.range("notif:u3", 0, -1)).thenReturn(List.of(
                objectMapper.writeValueAsString(n2), // LPUSH 순서: 최신이 앞
                objectMapper.writeValueAsString(n1)));

        List<Notification> result = service.findByUserId("u3");

        assertThat(result).hasSize(2);
        assertThat(result.get(0).dedupKey()).isEqualTo("k2");
        assertThat(result.get(1).dedupKey()).isEqualTo("k1");
    }

    @Test
    void findByUserId_nullList_returnsEmpty() {
        when(redis.opsForList()).thenReturn(listOps);
        when(listOps.range(anyString(), anyLong(), anyLong())).thenReturn(null);

        assertThat(service.findByUserId("nobody")).isEmpty();
    }

    @Test
    void findByUserId_emptyList_returnsEmpty() {
        when(redis.opsForList()).thenReturn(listOps);
        when(listOps.range(anyString(), anyLong(), anyLong())).thenReturn(List.of());

        assertThat(service.findByUserId("nobody")).isEmpty();
    }

    @Test
    void findByUserId_skipsMalformedJson_keepsValidOnes() throws Exception {
        when(redis.opsForList()).thenReturn(listOps);
        Notification valid = new Notification("a", "u4", "NEW_COMMENT", "{}", "k1",
                Instant.parse("2026-06-13T10:00:00Z"));
        when(listOps.range("notif:u4", 0, -1)).thenReturn(List.of(
                "this-is-not-json",                       // 깨진 항목 → 건너뜀
                objectMapper.writeValueAsString(valid))); // 정상 항목 → 포함

        List<Notification> result = service.findByUserId("u4");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo("a");
    }
}
