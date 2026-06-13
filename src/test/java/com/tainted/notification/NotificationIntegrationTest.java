package com.tainted.notification;

import io.restassured.RestAssured;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.apache.kafka.clients.producer.ProducerConfig.*;
import static org.hamcrest.Matchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class NotificationIntegrationTest {

    @Container
    static KafkaContainer kafka = new KafkaContainer(
            DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(
            DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        r.add("spring.data.redis.host", redis::getHost);
        r.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @LocalServerPort
    int port;

    KafkaTemplate<String, String> producer;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        producer = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of(
                BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                KEY_SERIALIZER_CLASS_CONFIG, "org.apache.kafka.common.serialization.StringSerializer",
                VALUE_SERIALIZER_CLASS_CONFIG, "org.apache.kafka.common.serialization.StringSerializer"
        )));
    }

    // ─── 보조 메서드 ────────────────────────────────────────────────────────────

    /**
     * 비동기 Kafka 소비를 기다리는 폴링 헬퍼.
     * GET /{path} 를 최대 {@code maxAttempts}회 호출하여 응답 배열 크기가 expectedSize 이상이 될 때까지 대기.
     */
    private void awaitNotificationCount(String userId, int expectedSize, int maxAttempts) throws InterruptedException {
        for (int i = 0; i < maxAttempts; i++) {
            int count = given()
                    .when().get("/internal/notifications/" + userId)
                    .then().statusCode(200)
                    .extract().jsonPath().getList("$").size();
            if (count >= expectedSize) {
                return;
            }
            Thread.sleep(300);
        }
        throw new AssertionError("알림이 " + maxAttempts * 300 + "ms 내에 도달하지 않았습니다. userId=" + userId);
    }

    // ─── 테스트 케이스 ──────────────────────────────────────────────────────────

    @Test
    void commentCreated_producesNewCommentNotification() throws Exception {
        String eventId = "evt-comment-001";
        String json = "{\"eventId\":\"" + eventId + "\",\"postId\":\"p1\",\"commentId\":\"c1\"," +
                "\"postAuthorUserId\":\"u1\",\"role\":\"empathic\",\"occurredAt\":\"2026-06-13T10:00:00Z\"}";

        producer.send("comment.created", json).get();

        awaitNotificationCount("u1", 1, 20);

        given().when().get("/internal/notifications/u1")
                .then().statusCode(200)
                .body("[0].userId", equalTo("u1"))
                .body("[0].type", equalTo("NEW_COMMENT"))
                .body("[0].dedupKey", equalTo("NEW_COMMENT:" + eventId));
    }

    @Test
    void commentCreated_dedup_sameEventIdSkipped() throws Exception {
        String eventId = "evt-comment-dedup-001";
        String json = "{\"eventId\":\"" + eventId + "\",\"postId\":\"p2\",\"commentId\":\"c2\"," +
                "\"postAuthorUserId\":\"u2\",\"role\":\"analytical\",\"occurredAt\":\"2026-06-13T10:01:00Z\"}";

        // 동일 이벤트를 두 번 발행
        producer.send("comment.created", json).get();
        producer.send("comment.created", json).get();

        awaitNotificationCount("u2", 1, 20);
        Thread.sleep(600); // 두 번째 메시지가 소비될 충분한 시간

        // 중복 스킵 — 여전히 1개
        given().when().get("/internal/notifications/u2")
                .then().statusCode(200)
                .body("$.size()", equalTo(1));
    }

    @Test
    void graphUpdated_producesGraphUpdatedNotification() throws Exception {
        String eventId = "evt-graph-001";
        String json = "{\"eventId\":\"" + eventId + "\",\"userId\":\"u3\",\"diaryId\":\"d1\"," +
                "\"nodeCount\":5,\"occurredAt\":\"2026-06-13T10:02:00Z\"}";

        producer.send("graph.updated", json).get();

        awaitNotificationCount("u3", 1, 20);

        given().when().get("/internal/notifications/u3")
                .then().statusCode(200)
                .body("[0].userId", equalTo("u3"))
                .body("[0].type", equalTo("GRAPH_UPDATED"))
                .body("[0].dedupKey", equalTo("GRAPH_UPDATED:" + eventId));
    }

    @Test
    void getNotifications_unknownUser_returnsEmptyList() {
        given().when().get("/internal/notifications/no-such-user")
                .then().statusCode(200)
                .body("$.size()", equalTo(0));
    }
}
