# 알려진 한계 (notification, DB-less)

이 산출물에는 **quarantine 된 테스트가 없다** — 생성된 4개 테스트 전부 결정적으로 GREEN.
아래는 도구 결정성 실패가 아닌 **자동 생성 커버리지의 정직한 한계**다.

## 1. read API 의 "비어 있지 않은 알림 목록" 분기 미커버 (자동 생성 한계, quarantine 아님)

`GET /internal/notifications/{userId}` 는 Redis List(`notif:<userId>`) 상태에 의존한다.
도구 1 탐색은 Redis 를 결정적으로 시드하지 못하므로(`graph.json` 의 GET path `requiredSeeds: []`),
생성 테스트 `GetNotificationsTest.s200_1` 은 **빈 List → 200 `[]`** 만 단언한다.

→ "사용자에게 알림이 N개 있을 때 최신순으로 반환" 경로는 이 블랙박스 자동 생성으로는 커버되지
않는다. 커버하려면 Kafka 이벤트(`comment.created`/`graph.updated`)를 먼저 발행해 Redis 를
선시드한 뒤 read 결과를 검증하는 **상태 결합(stateful) 시나리오**가 필요한데, 이는 현재 도구의
per-endpoint 결정적 합성 범위 밖이다. 테스트를 약화시키지 않고 빈-목록 단언으로 정직하게 남겼다.

## 2. Kafka consumer 의 Redis side-effect 직접 단언 없음

`CommentCreatedConsumerTest_X1` / `GraphUpdatedConsumerTest_X1` 은 토픽에 이벤트를 발행하고
**consumer 가 예외 없이 처리**되는지(SQL-less consumer)만 확인한다. consumer 가 Redis 에 실제로
`SADD`/`LPUSH` 했는지를 테스트에서 직접 단언하지는 않는다 — 도구 1은 이 Redis 명령을 graph.json
의 `sql[]`(SADD/LPUSH) 로 캡처했지만, 런 하니스에 Redis 어설션 adapter 가 없어 생성 테스트는
Redis read-back 단언을 합성하지 않는다. (consumer 처리 중 예외가 나면 테스트가 깨지므로 회귀
가드로서는 유효.)

## 3. 적용되지 않은 알려진 도구 결정성 실패 (참고)

다음 알려진 실패 패턴은 notification 에서는 **발생하지 않았다**:

- **요청별 UUID/timestamp Kafka 어설션**: notification 은 Kafka 를 CONSUME 만 하고 outbound
  produce 가 없다(도구 1의 `capturedEventEmits: 0`). 따라서 비결정 필드를 단언하는 outbound
  Kafka 어설션이 애초에 합성되지 않는다.
- **empty-path-var 404-vs-400**: `GET /internal/notifications/` (빈 path-var)는 Spring 이
  정적 리소스 404(ProblemDetail)로 일관 응답하고, 생성 테스트 `s404_1` 이 그 실제 404 를
  결정적으로 단언한다 — flaky 하지 않다.
- **flaky captured-status**: 관측되지 않음(두 차례 연속 run 동일 GREEN).
