# notification-service

Kafka 이벤트를 소비해 알림을 생성하고 Redis로 중복을 제거하는 **Consumer-Only** 마이크로서비스입니다.

> 전체 시스템: [tainted-spring-msa](https://github.com/baekchangjoon/tainted-spring-msa)

---

## 역할

notification-service는 **아웃바운드 REST 호출이 전혀 없는 Consumer-Only 서비스**입니다.

- Kafka 토픽(`graph.updated`, `comment.created`)을 구독합니다.
- 수신된 이벤트를 바탕으로 알림 레코드를 생성하고 Redis에 저장합니다.
- `dedupKey = type:eventId` 조합으로 동일 이벤트의 중복 알림 생성을 방지합니다.
- 알림 대상은 이벤트 페이로드의 식별자(`userId`, `postAuthorUserId`)만으로 결정합니다. 별도의 외부 서비스 조회는 수행하지 않습니다.
- 내부 전용 조회 API(`GET /internal/notifications/{userId}`)를 통해 특정 사용자의 알림 목록을 제공합니다.

---

## 기술 스택

| 항목 | 내용 |
|---|---|
| 언어 / 런타임 | Java 17 |
| 프레임워크 | Spring Boot 3.3.5 |
| 빌드 도구 | Gradle |
| 메시지 브로커 | Apache Kafka |
| 캐시 / 저장소 | Redis (DB index 3) |
| 서비스 포트 | 8087 |
| 통합 테스트 | Testcontainers (Redis + Kafka) + RestAssured (4 tests) |
| 컨테이너 | Docker |

---

## 빌드 & 테스트

> 통합 테스트에 **Docker**가 필요합니다 (Testcontainers가 Redis·Kafka 컨테이너를 자동으로 기동합니다).

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./gradlew build
```

---

## 주요 API

### 알림 목록 조회 (내부 전용)

```
GET /internal/notifications/{userId}
```

특정 사용자에게 발송된 알림 목록을 반환합니다.

**예시**

```bash
curl -s http://localhost:8087/internal/notifications/user-123 | jq .
```

**응답 예시**

```json
[
  {
    "id": "notif-abc",
    "userId": "user-123",
    "type": "GRAPH_UPDATED",
    "eventId": "evt-001",
    "createdAt": "2026-06-13T10:00:00Z"
  }
]
```

---

## 이벤트

### 소비 (Inbound)

| 토픽 | 수신자 필드 | 설명 |
|---|---|---|
| `graph.updated` | `userId` | 그래프 업데이트 이벤트 수신 → 해당 사용자에게 알림 생성 |
| `comment.created` | `postAuthorUserId` | 댓글 생성 이벤트 수신 → 게시글 작성자에게 알림 생성 |

### 중복 제거 (Dedup)

- **dedupKey** = `{type}:{eventId}`
- Redis에 해당 키가 이미 존재하면 알림을 생성하지 않습니다.
- 동일 이벤트가 Kafka에서 재전달(at-least-once)되더라도 알림이 중복 생성되지 않습니다.

> 이 서비스는 이벤트를 발행(Produce)하지 않습니다. **Consumer-Only**입니다.

---

## Docker

```bash
# 이미지 빌드
docker build -t tainted-spring/notification:0.1.0 .

# 컨테이너 실행 (Redis·Kafka는 별도 실행 필요)
docker run -p 8087:8087 tainted-spring/notification:0.1.0
```

이미지 태그: `tainted-spring/notification:0.1.0`

---

## 라이선스

[MIT License](./LICENSE) © 2026 baekchangjoon
