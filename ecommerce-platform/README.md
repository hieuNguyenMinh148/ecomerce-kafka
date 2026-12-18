# E-commerce Microservices Platform

Hệ thống bán hàng microservices (Java 21, Spring Boot 3.5, Kafka, Redis, PostgreSQL, AWS).
Tài liệu kiến trúc: [`docs/architecture/PHASE1-ARCHITECTURE.md`](docs/architecture/PHASE1-ARCHITECTURE.md).

## Trạng thái

| Phase | Nội dung | Trạng thái |
|---|---|---|
| 1 | Kiến trúc | Đã duyệt |
| 2 | Nền tảng và hạ tầng local | **Code đã viết, CHƯA được compile/test** (xem bên dưới) |
| 3-8 | Services, saga, AWS, CI/CD | Chưa bắt đầu |

### Điều chưa được kiểm chứng ở Phase 2

Môi trường viết code không tải được thư viện từ Maven Central và không có Docker, nên **chưa có lệnh `mvn` hay `docker compose` nào được chạy thành công**. Đã kiểm tra: file XML/YAML hợp lệ, script bash đúng cú pháp, mã Java qua được bước phân tích cú pháp. Chưa kiểm tra: biên dịch, unit test, integration test, docker-compose. Hãy chạy các lệnh dưới đây và gửi lại lỗi nếu có.

## Yêu cầu

- JDK 21, Maven 3.9+
- Docker và Docker Compose v2 (cho hạ tầng local và integration test)

## Chạy kiểm tra

```bash
# 1. Biên dịch và chạy unit test (không cần Docker)
./scripts/verify.sh

# 2. Thêm integration test với Testcontainers (cần Docker)
./scripts/verify.sh --with-it

# 3. Dựng hạ tầng local (Postgres, Redis, Kafka + topics)
./scripts/dev-up.sh
docker compose ps
```

Kết quả mong đợi: build `SUCCESS`; `dev-up.sh` kết thúc bằng danh sách topic (12 topic gốc, mỗi topic có 3 retry và 1 dlt); `psql` thấy 8 database `*_db`.

## Cấu trúc

```text
backend/
  pom.xml                       parent POM (Spring Boot 3.5.6, Spring Cloud 2025.0.0)
  common/
    common-events/              EventEnvelope, EventJson, Topics, EventHeaders
    common-exception/           ErrorResponse, BusinessException, GlobalExceptionHandler
    common-observability/       CorrelationIdFilter, metrics tags, observability-defaults.yml
    common-security/            Resource server JWT (RS256 qua JWKS), JwtAuthoritiesConverter
    common-outbox/              Outbox, relay, inbox, IdempotentConsumer, migration SQL
infrastructure/                 docker, kafka, monitoring (terraform ở Phase 7)
scripts/                        dev-up, dev-down, verify
docs/                           kiến trúc, ADR
```

## Sơ đồ cổng (local)

| Service | Cổng | Service | Cổng |
|---|---|---|---|
| api-gateway | 8080 | order-service | 8085 |
| user-service | 8081 | payment-service | 8086 |
| product-service | 8082 | shipping-service | 8087 |
| inventory-service | 8083 | notification-service | 8088 |
| cart-service | 8084 | order-orchestrator | 8089 |

Hạ tầng: Postgres 5432, Redis 6379, Kafka 9092, Kafka UI 8090 (profile `tools`), Prometheus 9090, Grafana 3001, Jaeger 16686 (profile `observability`).

Mỗi service có database `<tên>_db` và role `<tên>_svc` riêng (user, product, inventory, order, orchestrator, payment, shipping, notification). Mật khẩu local nằm trong `.env` (được git bỏ qua).

## Cách một service dùng các module common

**pom.xml**

```xml
<dependency><groupId>com.company.ecommerce</groupId><artifactId>common-events</artifactId></dependency>
<dependency><groupId>com.company.ecommerce</groupId><artifactId>common-exception</artifactId></dependency>
<dependency><groupId>com.company.ecommerce</groupId><artifactId>common-observability</artifactId></dependency>
<dependency><groupId>com.company.ecommerce</groupId><artifactId>common-security</artifactId></dependency>
<dependency><groupId>com.company.ecommerce</groupId><artifactId>common-outbox</artifactId></dependency>
```

**application.yml**

```yaml
spring:
  application:
    name: order-service
  config:
    import: classpath:observability-defaults.yml
  datasource:
    url: jdbc:postgresql://localhost:5432/order_db
    username: order_svc
    password: ${ORDER_DB_PASSWORD}          # biến môi trường, lấy từ AWS Secrets Manager khi deploy
  flyway:
    locations: classpath:db/migration,classpath:db/outbox
  kafka:
    bootstrap-servers: localhost:9092
    producer:
      acks: all
      properties:
        enable.idempotence: true
  security:
    oauth2:
      resourceserver:
        jwt:
          jwk-set-uri: http://localhost:8081/.well-known/jwks.json
server:
  port: 8085
```

**Ghi event trong cùng transaction với thay đổi nghiệp vụ**

```java
@Transactional
public void createOrder(...) {
    orderRepository.save(order);
    var envelope = EventEnvelope.create("OrderCreated", 1, order.getId().toString(), order.getVersion(),
            OutboxPublisher.currentCorrelationId(), null, null, payload);
    outboxPublisher.publish(new OutboxMessage(Topics.ORDER_EVENTS, "Order",
            order.getId().toString(), order.getId().toString(), envelope));
}
```

**Consumer idempotent**

```java
idempotentConsumer.process("order-service.payment-events", envelope.eventId(), () -> handle(envelope));
// Chỉ ack offset SAU khi process() trả về (đã commit).
```

## Lưu ý bảo mật

- Không commit `.env`. Mật khẩu trong `.env` chỉ dành cho máy local.
- `/actuator/prometheus` và `/actuator/health` được mở không cần JWT. Không được route `/actuator/**` qua gateway/ALB ra Internet.
- Ở AWS, secret lấy từ Secrets Manager qua task role (Phase 7); MSK dùng IAM auth nên không có mật khẩu Kafka.
