package com.tainted.notification.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tainted.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.*;

/**
 * NotificationKafkaConsumer 순수 단위 테스트 — 리스너 메서드를 페이로드와 함께 직접 호출.
 * 정상 소비 / 필수필드 결측 스킵 / 파싱 실패(예외 삼킴) 경로를 모두 검증한다.
 */
@ExtendWith(MockitoExtension.class)
class NotificationKafkaConsumerTest {

    @Mock
    NotificationService notificationService;

    ObjectMapper objectMapper = new ObjectMapper();
    NotificationKafkaConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new NotificationKafkaConsumer(notificationService, objectMapper);
    }

    // ─── graph.updated ──────────────────────────────────────────────────────────

    @Test
    void onGraphUpdated_validEvent_savesWithUserIdAndType() {
        String msg = "{\"eventId\":\"e1\",\"userId\":\"u1\",\"diaryId\":\"d1\",\"nodeCount\":5}";

        consumer.onGraphUpdated(msg);

        verify(notificationService).save("u1", "GRAPH_UPDATED", msg, "e1");
    }

    @Test
    void onGraphUpdated_missingEventId_skipsSave() {
        String msg = "{\"userId\":\"u1\",\"diaryId\":\"d1\"}";

        consumer.onGraphUpdated(msg);

        verifyNoInteractions(notificationService);
    }

    @Test
    void onGraphUpdated_missingUserId_skipsSave() {
        String msg = "{\"eventId\":\"e1\",\"diaryId\":\"d1\"}";

        consumer.onGraphUpdated(msg);

        verifyNoInteractions(notificationService);
    }

    @Test
    void onGraphUpdated_malformedJson_swallowsExceptionAndSkips() {
        consumer.onGraphUpdated("{not valid json");

        verifyNoInteractions(notificationService);
    }

    // ─── comment.created ────────────────────────────────────────────────────────

    @Test
    void onCommentCreated_validEvent_savesWithPostAuthorAndType() {
        String msg = "{\"eventId\":\"c1\",\"postId\":\"p1\",\"commentId\":\"cm1\"," +
                "\"postAuthorUserId\":\"author-9\",\"role\":\"empathic\"}";

        consumer.onCommentCreated(msg);

        verify(notificationService).save("author-9", "NEW_COMMENT", msg, "c1");
    }

    @Test
    void onCommentCreated_missingEventId_skipsSave() {
        String msg = "{\"postAuthorUserId\":\"author-9\"}";

        consumer.onCommentCreated(msg);

        verifyNoInteractions(notificationService);
    }

    @Test
    void onCommentCreated_missingPostAuthorUserId_skipsSave() {
        String msg = "{\"eventId\":\"c1\",\"postId\":\"p1\"}";

        consumer.onCommentCreated(msg);

        verifyNoInteractions(notificationService);
    }

    @Test
    void onCommentCreated_malformedJson_swallowsExceptionAndSkips() {
        consumer.onCommentCreated("}}garbage");

        verifyNoInteractions(notificationService);
    }
}
