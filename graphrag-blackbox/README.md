# graph-rag Method 1 — notification 블랙박스 테스트 (DB-less)

graph-rag-test-generator(도구 1 = graph-rag-builder 분석, 도구 2 = test-generator 합성)로
`notification` 마이크로서비스에 대해 **out-of-process 블랙박스 RestAssured 테스트**를
결정적으로 생성하고, 떠 있는 docker-compose 스택에 대해 GREEN으로 실행한 산출물이다.

`notification` 은 이 모노레포에서 **첫 DB-less 서비스**다 — 관계형 DB 없이 **Redis + Kafka**
만 쓴다. (Kafka CONSUMER: `comment.created`·`graph.updated` 구독 → Redis(dedup SET + 사용자별
List)에 알림 적재. REST read API `GET /internal/notifications/{userId}` 로 Redis List 조회.)

생성 시점 결과: **엔드포인트 3개**(HTTP 1 + Kafka consumer 2) → **테스트 4개**
(HTTP 2 scenario + Kafka consumer 2) → **4/4 GREEN, quarantine 0**.

---

## DB-less 핸들링 — 무엇이 동작했나 (스케일링용 핵심 결론)

도구 1(`graph-rag-builder`)은 `--sut-compose` 에서 DB 종류를 **자동 탐지**해 JDBC dialect/seed
배선에 쓴다. 탐지기 `ComposeInspector.detectDb()` 는 compose 안에 postgres/mysql/mariadb
서비스가 **하나도 없으면 `IllegalStateException("no DB service ...")` 로 죽는다.** 또한 분석
모드의 `AnalysisEnvironment` 는 (redis/kafka 와 달리) **DB Testcontainer 를 무조건 기동**하고
SUT 프로세스에 `JDBC_URL` env 를 주입한다.

플랫폼 compose 에는 `notification` 이 안 쓰는 **postgres·mysql 가 둘 다** 존재한다. 따라서:

1. `--db-service` 를 생략하면 detectDb 가 compose 순회 첫 DB 서비스를 집어 **비결정적**이다
   (postgres/mysql 중 무엇이 잡힐지 보장 없음).
2. 그래서 **`--db-service postgres` 를 명시**해 탐지를 결정적으로 고정한다.
3. 도구 1은 throwaway postgres Testcontainer 를 띄우고 `JDBC_URL` 을 주입하지만,
   **`notification` 은 클래스패스에 JPA/JDBC starter 가 없고**(`build.gradle`: web·data-redis·
   validation·actuator·kafka 만) **datasource 설정도 없다.** → Spring 이 datasource
   autoconfiguration 을 아예 시도하지 않아 **JDBC 풀을 열지 않는다.** postgres 컨테이너는
   기동되지만 SUT 가 연결하지 않아 무해하다. SUT 는 **Redis + Kafka 만으로 정상 부팅**한다.

> **결론:** DB-less 서비스는 `--db-service postgres` 를 더미로 넘기되 `--with-redis --with-kafka`
> 로 실제 의존을 켠다. SUT 가 datasource 를 클래스패스/설정에 두지 않는 한 더미 DB 는 무해하다
> (실제로 SUT 가 뜨는지 부팅 로그로 반드시 확인). detectDb 가 DB 0개 compose 에서 죽으므로,
> compose 에 DB 가 전혀 없다면 더미 DB 서비스를 가진 compose 를 넘기거나 빌더에 no-DB 경로를
> 추가해야 한다 — 이 모노레포 플랫폼 compose 는 (다른 서비스용) postgres 가 이미 있어 그대로 썼다.

캡처 측면(도구 1이 실제로 한 일):
- 도구 1이 Kafka consumer 경로(`comment.created`·`graph.updated`)에 합성 이벤트를 발행하고
  consumer 가 Redis 에 쓴 **`SADD notif:dedup`, `LPUSH notif:<userId>`** 를, GET 경로에서는
  **`LRANGE notif:<userId> 0 -1`** 를 SQL 캡처 backend 로 잡았다(graph.json `sql[]`, `sqlKind`
  = SADD/LPUSH/LRANGE, `tableName` 공란). → **DB-less 서비스의 Redis 명령이 "SQL" 로 캡처됨.**

런 하니스(`:e2e:test` / `TestScope`) DB-less 처리:
- `TestScope.create()` 가 `env.require("JDBC_URL")` 로 **JDBC_URL 존재를 강제**한다(값만 있으면 됨,
  JDBC adapter 는 `"plain"` 이고 생성 테스트가 `scope.jdbc()` 를 호출하지 않아 실제 연결 없음).
  → DB-less 서비스는 **더미 `JDBC_URL=jdbc:none://dbless-notification`** 를 넘기면 된다.
- Kafka 가 필요하므로 `KAFKA_BOOTSTRAP_SERVERS=localhost:9092` 를 넘긴다. Redis 는 하니스가
  직접 쓰지 않는다(테스트가 REST/Kafka 로만 SUT 와 상호작용, Redis 는 SUT 내부 상태).

---

## 생성된 테스트 (4 tests, 3 classes)

| 클래스 | 테스트 | 검증 |
|---|---|---|
| `GetNotificationsTest` | `s200_1` | `GET /internal/notifications/probe-userId-95477` → **200** (시드 안 된 Redis → 빈 List `[]`, 결정적) |
| `GetNotificationsTest` | `s404_1` | `GET /internal/notifications/` (빈 path-var) → **404** ProblemDetail (empty-path-var → 정적 리소스 404, 결정적) |
| `CommentCreatedConsumerTest_X1` | `kafka_comment_created_x1` | `comment.created` 발행 → consumer 가 예외 없이 처리(Redis side-effect) |
| `GraphUpdatedConsumerTest_X1` | `kafka_graph_updated_x1` | `graph.updated` 발행 → consumer 가 예외 없이 처리(Redis side-effect) |

**커버리지 정직 고지:** read API(`GET`)는 Redis List 상태에 의존한다. 도구 1 탐색은 Redis 를
결정적으로 시드하지 못하므로 **빈 List(200 `[]`)** 만 단언한다(`requiredSeeds: []`). "비어 있지 않은
알림 목록" 분기는 이 블랙박스 자동 생성 경로로는 커버되지 않는다 — 그건 Kafka 이벤트로 Redis 를
선시드한 뒤 read 를 검증하는 상태 결합 시나리오가 필요하다(자동 생성 한계, quarantine 아님).

**Quarantine: 없음.** 알려진 도구 결정성 실패(요청별 UUID/timestamp Kafka 어설션·flaky
captured-status·empty-path-var 404-vs-400)는 발생하지 않았다 — notification 은 Kafka 를
CONSUME 만 하고(outbound produce 0 → UUID 어설션 자체가 없음), s404 테스트는 실제 404 를
결정적으로 단언한다.

---

## 재현 (exact reproduce)

전제: JDK 17(corretto), Docker, graph-rag jars 빌드됨.

```bash
export JAVA_HOME=/Users/changjoonbaek/Library/Java/JavaVirtualMachines/corretto-17.0.18/Contents/Home

# 0) SUT jar 빌드 (notification 메인 repo)
cd /Users/changjoonbaek/github_tainted-spring/tainted-spring-notification
./gradlew bootJar -x test     # -> build/libs/notification-service-0.1.0.jar

# 1) 도구 1 (분석) — DB-less: --db-service postgres(더미) + --with-redis --with-kafka
cd /Users/changjoonbaek/github_graph-rag-test-generator/graph-rag
W=$PWD/.work/notification
./gradlew :graph-rag-builder:run --args="build \
  --sut-src   /Users/changjoonbaek/github_tainted-spring/tainted-spring-notification/src/main/java \
  --sut-resources /Users/changjoonbaek/github_tainted-spring/tainted-spring-notification/src/main/resources \
  --sut-jar   /Users/changjoonbaek/github_tainted-spring/tainted-spring-notification/build/libs/notification-service-0.1.0.jar \
  --sut-compose /Users/changjoonbaek/github_tainted-spring/tainted-spring-platform/docker-compose.yml \
  --sut-id notification --db-service postgres --with-kafka --with-redis \
  --sut-java-home $JAVA_HOME \
  --out $W/graph-out"

# 2) 도구 2 (합성) — 엔드포인트 3개 각각
for r in get-notifications kafka-comment-created kafka-graph-updated; do
  ./gradlew -q :test-generator:run --args="generate \
    --request $W/requests/request-$r.json --graph $W/graph-out --out $W/generated"
done
# (request-*.json 은 이 디렉터리의 requests/ 에 보관됨)

# 3) SUT 스택 기동
cd /Users/changjoonbaek/github_tainted-spring/tainted-spring-platform
docker compose -p grnotification -f docker-compose.yml up -d --build notification
# notification 이 healthy 될 때까지 대기 (host port 8087, kafka 9092, redis 6379)

# 4) :e2e:test 하니스로 실행 — DB-less: 더미 JDBC_URL + KAFKA_BOOTSTRAP
cd /Users/changjoonbaek/github_graph-rag-test-generator/graph-rag
cp -R $W/generated/io  e2e/build/generated-tests/
cp $W/generated/junit-platform.properties  e2e/src/test/resources/
APP_BASE_URI=http://localhost:8087 \
JDBC_URL=jdbc:none://dbless-notification \
KAFKA_BOOTSTRAP_SERVERS=localhost:9092 \
  ./gradlew :e2e:test --rerun
# 기대: 4 tests, 0 failures, 0 errors, 0 skipped
```

## 정리 (cleanup)

```bash
# 하니스에 복사한 생성 테스트 + junit props 제거
cd /Users/changjoonbaek/github_graph-rag-test-generator/graph-rag
rm -rf e2e/build/generated-tests/io
rm -f  e2e/src/test/resources/junit-platform.properties

# SUT 스택 down (볼륨 포함)
docker compose -p grnotification -f /Users/changjoonbaek/github_tainted-spring/tainted-spring-platform/docker-compose.yml down -v
```

## 이 디렉터리 구성

```
graphrag-blackbox/
├── README.md                       # 이 문서
├── generated-tests/                # 도구 2 산출 RestAssured 테스트 소스 + junit props
│   ├── io/graphrag/generated/notification/*.java
│   └── junit-platform.properties
├── generation-result.json          # 도구 2 합성 결과(파일 목록·병렬안전성)
├── graph/
│   ├── graph.json                  # 도구 1 캡처 그래프(엔드포인트·path·Redis 'sql'·kafka consumer)
│   └── exploration-report.json     # 분기 커버리지 리포트 (app branch 10/20)
└── requests/                       # 도구 2 입력 요청 스펙(엔드포인트별)
```

생성 환경: corretto-17.0.18, Docker 29.5.3, graph-rag @ 분석모드(otel SQL 캡처 backend).
authMode=DISABLED (notification 엔드포인트는 인증 없음).
