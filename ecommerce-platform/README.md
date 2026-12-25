# E-commerce Microservices Platform

Hệ thống bán hàng microservices: Java 21, Spring Boot 3.5, Kafka, Redis, PostgreSQL, AWS (ECS Fargate, MSK, RDS, ElastiCache, Secrets Manager), Terraform, GitHub Actions.

Tài liệu: [`docs/architecture/PHASE1-ARCHITECTURE.md`](docs/architecture/PHASE1-ARCHITECTURE.md) (kiến trúc và ADR) và
[`docs/PHASE4-GUIDE.md`](docs/PHASE4-GUIDE.md) (saga, thanh toán, vận chuyển, thông báo, hủy đơn).

## Trạng thái

| Phase | Nội dung | Trạng thái |
|---|---|---|
| 1 | Kiến trúc | Đã duyệt |
| 2 | Nền tảng: module `common-*`, outbox/inbox, hạ tầng local | Đã viết, build đang được kiểm chứng |
| 3 | user, product, inventory, cart, order | Đã viết, chưa compile hết |
| 4 | orchestrator + saga, payment, shipping, notification, hủy đơn, Kafka retry/DLT | Đã viết, chưa compile hết |
| 5 | API gateway, RBAC đầu cuối, rate limit, tracing, resilience | Chưa làm |
| 6 | Test tổng: contract, lỗi phân tán, k6 | Chưa làm |
| 7 | Terraform và triển khai AWS | Chưa làm |
| 8 | CI/CD, hardening, frontend | Chưa làm |

"Chưa compile hết": code được viết trong môi trường không build được; mọi lỗi biên dịch còn sót sẽ lộ ra khi bạn build lần đầu. Hãy gửi lại lỗi `[ERROR]` đầu tiên để sửa.

## Yêu cầu

JDK 21 (khuyên dùng; JDK mới hơn cần Lombok mới hơn), Maven 3.9+, Docker. Trên Windows dùng WSL2 (các script là bash) và để dự án trong thư mục Linux, tránh OneDrive và đường dẫn có dấu cách.

## Chạy

```bash
./scripts/dev-up.sh                          # Postgres, Redis, Kafka, topic
mvn -f backend/pom.xml -DskipTests install   # build các module
./scripts/verify.sh                          # unit test (thêm --with-it cho integration test, cần Docker)
./scripts/run-all.sh                         # chạy 9 service
source scripts/dev-env.sh && ./scripts/smoke-phase4.sh   # kiểm thử end-to-end
./scripts/stop-all.sh
```

## Cổng

| Service | Cổng | Service | Cổng |
|---|---|---|---|
| user | 8081 | payment | 8086 |
| product | 8082 | shipping | 8087 |
| inventory | 8083 | notification | 8088 |
| cart | 8084 | order-orchestrator | 8089 |
| order | 8085 | Kafka UI (`--profile tools`) | 8090 |

Swagger UI: `http://localhost:<cổng>/swagger-ui.html`. Hạ tầng: Postgres 5432, Redis 6379, Kafka 9092.

## Cấu trúc

```text
backend/common/        events, exception, observability, security, outbox (thư viện dùng chung)
backend/services/      user, product, inventory, cart, order, payment, shipping, notification
backend/orchestrator/  order-orchestrator (saga)
infrastructure/        docker-compose, topic Kafka, monitoring
scripts/               dev-up, run-all, smoke test, ...
docs/                  kiến trúc, ADR, hướng dẫn từng phase
```

## Bảo mật khi phát triển

Không commit `.env` hay `*.pem`. Mật khẩu trong `.env` chỉ dành cho máy local. Trên AWS mọi bí mật lấy từ Secrets Manager qua task role (Phase 7). Không cho `/actuator/**` đi qua gateway hay ALB ra Internet.
