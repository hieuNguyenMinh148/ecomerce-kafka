# PHASE 1: Kiến trúc hệ thống E-commerce Microservices

> Phạm vi: chỉ thiết kế, chưa có code. Chờ duyệt trước khi sang Phase 2.
> Ngăn xếp: Java 21, Spring Boot 3.x, PostgreSQL, Kafka, Redis, AWS (ECS Fargate), Terraform, GitHub Actions.
> Ràng buộc thực tế: dự án chạy bằng credit AWS Free Tier (xem ADR-009), nên kiến trúc có **bốn tầng môi trường** để không cháy credit.

---

## 1. Kiến trúc tổng thể

```mermaid
flowchart TB
  subgraph CL["Clients"]
    CP["Customer Portal<br/>Next.js"]
    AP["Admin Portal<br/>Next.js"]
  end

  GW["API Gateway<br/>Spring Cloud Gateway<br/>JWT, RBAC, rate limit, correlation-id"]
  CP --> GW
  AP --> GW

  subgraph SVC["Domain services (mỗi service = 1 ECS Service độc lập)"]
    USR["user-service"]
    PRD["product-service"]
    INV["inventory-service"]
    CRT["cart-service"]
    ORD["order-service"]
    PAY["payment-service"]
    SHP["shipping-service"]
    NTF["notification-service"]
    ORC["order-orchestrator"]
  end

  GW --> SVC

  KAFKA[("Kafka<br/>events + commands")]
  REDIS[("Redis<br/>cache, cart, rate limit")]
  DBS[("PostgreSQL<br/>database per service")]

  SVC <-->|"outbox → publish / consume"| KAFKA
  SVC --> REDIS
  SVC -->|"mỗi service chỉ truy cập DB của mình"| DBS
  GW --> REDIS
```

**Nguyên tắc cốt lõi**

1. Giao tiếp đồng bộ (REST) chỉ cho truy vấn và thao tác của người dùng. Mọi luồng nghiệp vụ phân tán đi qua Kafka.
2. Không service nào đọc DB của service khác. Cần dữ liệu thì gọi API hoặc giữ bản sao (read model) cập nhật bằng event.
3. Order Orchestrator giữ trạng thái saga trong DB riêng, mọi service tham gia chỉ làm theo command và trả event.
4. Mọi event/command ghi qua **Transactional Outbox**, mọi consumer **idempotent**.

---

## 2. Trách nhiệm từng service

| Service | Trách nhiệm chính | Giao tiếp | Lưu trữ |
|---|---|---|---|
| **api-gateway** | Định tuyến, xác thực JWT, kiểm tra role thô, rate limit, CORS, sinh/ chuyển `X-Correlation-Id` | REST tới các service | Redis (rate limit) |
| **user-service** | Đăng ký, đăng nhập, refresh token, RBAC, profile, địa chỉ, wishlist, phát hành JWT + JWKS | REST; phát `user.events`; nhận `audit.events` để tổng hợp audit log | PostgreSQL, Redis (denylist token) |
| **product-service** | CRUD sản phẩm, danh mục, ảnh (S3), giá, tìm kiếm/lọc, đánh giá | REST; phát `product.events` | PostgreSQL, Redis (cache), S3 |
| **inventory-service** | Tồn kho, reserve/release/confirm, chống oversell, lịch sử biến động, cảnh báo sắp hết | Nhận `inventory.commands`; phát `inventory.events`, `inventory.alerts` | PostgreSQL |
| **cart-service** | Giỏ hàng, tính tổng, hết hạn giỏ | REST | Redis (nguồn chính) |
| **order-service** | Tạo đơn (đồng bộ validate + snapshot giá), lịch sử, theo dõi, hủy theo luật, **chủ sở hữu trạng thái đơn** | REST; phát `order.events`; nhận `order.commands` | PostgreSQL |
| **order-orchestrator** | Điều phối saga, lưu trạng thái, retry, timeout, bù trừ, phục hồi sau restart | Nhận events; gửi commands | PostgreSQL |
| **payment-service** | Tạo/xác nhận/hoàn tiền, lịch sử giao dịch, adapter nhà cung cấp (mock trước) | Nhận `payment.commands`; phát `payment.events`; webhook | PostgreSQL |
| **shipping-service** | Tạo vận đơn, tính phí, cập nhật trạng thái, tracking | Nhận `shipping.commands`; phát `shipping.events` | PostgreSQL |
| **notification-service** | Email xác nhận đơn, thanh toán, vận chuyển; lịch sử thông báo; adapter email (SMTP/SES) | Consume nhiều topic | PostgreSQL |

**Ghi chú thiết kế**

- Validate khách hàng và sản phẩm (bước 2 của saga) được làm **đồng bộ trong order-service lúc tạo đơn**: kiểm tra qua REST tới product-service (có circuit breaker), chốt **snapshot giá** vào đơn. Orchestrator tin snapshot này, không gọi lại.
- Orchestrator **không ghi vào DB của order-service**. Nó gửi `order.commands` (`MarkOrderConfirmed`, `CancelOrder`) và order-service tự cập nhật rồi phát `OrderConfirmed`/`OrderCancelled`.
- Hủy đơn của khách (sau khi đã CONFIRMED) chạy bằng một saga hủy riêng (hoàn tiền, trả kho, hủy vận đơn), thiết kế chi tiết ở Phase 4.

---

## 3. Quyền sở hữu dữ liệu

| Service | Database | Bảng chính | Ghi chú |
|---|---|---|---|
| user-service | `user_db` | users, roles, permissions, user_roles, refresh_tokens, addresses, wishlist_items, audit_logs, outbox, inbox | `audit_logs` tổng hợp từ `audit.events` của mọi service (mục 10) |
| product-service | `product_db` | products, categories, product_images, reviews, outbox, inbox | Review "đã mua" xác minh bằng event từ order |
| inventory-service | `inventory_db` | stock, reservations, stock_movements, outbox, inbox | `UPDATE ... WHERE available >= qty` nguyên tử |
| order-service | `order_db` | orders, order_items, order_status_history, outbox, inbox | `UNIQUE(idempotency_key)` |
| order-orchestrator | `orchestrator_db` | saga_instance, saga_step_history, outbox, inbox | Trạng thái saga bền vững |
| payment-service | `payment_db` | payments, payment_transactions, refunds, outbox, inbox | `UNIQUE(order_id)`, webhook dedupe |
| shipping-service | `shipping_db` | shipments, shipment_events, shipping_rates, outbox, inbox | |
| notification-service | `notification_db` | notifications, templates, inbox | |
| cart-service | (không có DB) | Redis hash | Mất giỏ khi Redis mất dữ liệu là chấp nhận được |

Mọi bảng có `created_at`, `updated_at`; bảng có cạnh tranh ghi dùng cột `version` (optimistic locking). Migration bằng Flyway, mỗi service một thư mục `db/migration`.

**Triển khai vật lý**: mỗi service có *database và credentials riêng*. Ở môi trường tiết kiệm, 8 database này nằm trên **một** RDS instance. Ở production có thể tách instance theo mức tải.

---

## 4. Thiết kế Kafka

### 4.1 Quy ước

- **Command** là câu lệnh mệnh lệnh gửi tới một service (`ReserveInventory`). **Event** là sự thật đã xảy ra (`InventoryReserved`).
- Ánh xạ với danh sách trong đặc tả: `PaymentRequestedEvent` được mô hình hóa thành command `RequestPayment`, các event còn lại giữ nguyên tên.
- Key partition = `orderId` cho mọi topic saga, để thứ tự các bước của một đơn được giữ. Topic `product.events` dùng `productId`, `user.events` dùng `userId`.

### 4.2 Danh sách topic

| Topic | Producer | Consumer | Key | Nội dung |
|---|---|---|---|---|
| `order.events` | order-service | orchestrator, notification, product-service | orderId | OrderCreated, OrderConfirmed, OrderCancelled, OrderDelivered |
| `order.commands` | orchestrator | order-service | orderId | MarkOrderConfirmed, CancelOrder |
| `inventory.commands` | orchestrator | inventory-service | orderId | ReserveInventory, ConfirmInventory, ReleaseInventory |
| `inventory.events` | inventory-service | orchestrator | orderId | InventoryReserved, InventoryReservationFailed, InventoryConfirmed, InventoryConfirmationFailed, InventoryReleased |
| `inventory.alerts` | inventory-service | (admin/notification) | productId | LowStockDetected |
| `payment.commands` | orchestrator | payment-service | orderId | RequestPayment, RefundPayment |
| `payment.events` | payment-service | orchestrator, notification | orderId | PaymentSucceeded, PaymentFailed, PaymentRefunded, PaymentRefundFailed |
| `shipping.commands` | orchestrator | shipping-service | orderId | CreateShipment, CancelShipment |
| `shipping.events` | shipping-service | orchestrator, order-service, notification | orderId | ShipmentCreated, ShipmentFailed, ShipmentStatusChanged, ShipmentDelivered |
| `product.events` | product-service | inventory-service, cart-service | productId | ProductCreated, ProductUpdated, ProductDeleted, PriceChanged |
| `user.events` | user-service | notification | userId | UserRegistered, PasswordResetRequested |
| `audit.events` | tất cả service (qua outbox) | user-service | actorId | AuditRecorded (ai, làm gì, trên đối tượng nào, kết quả) |

### 4.3 Phong bì event (envelope) và version

```json
{
  "eventId": "uuid",
  "eventType": "InventoryReserved",
  "eventVersion": 1,
  "aggregateId": "order-uuid",
  "aggregateVersion": 3,
  "occurredAt": "2026-12-13T10:15:30Z",
  "correlationId": "uuid",
  "causationId": "uuid",
  "sagaId": "uuid",
  "payload": { }
}
```

- Định dạng JSON, lớp Java nằm trong `common-events`. Quy tắc tương thích: **chỉ thêm field tùy chọn** trong cùng version, consumer bỏ qua field lạ. Thay đổi phá vỡ thì tăng `eventVersion` và phát song song hai version trong giai đoạn chuyển.
- `eventId` là khóa dedupe cho consumer. `aggregateVersion` giúp consumer bỏ qua event cũ đến muộn.

### 4.4 Retry, DLT, consumer group, offset

- Retry không chặn (non-blocking) bằng `@RetryableTopic`: `<topic>-retry-0` (1 giây), `-retry-1` (10 giây), `-retry-2` (60 giây), sau đó `<topic>-dlt`.
- Lỗi không thể retry (dữ liệu sai định dạng, vi phạm nghiệp vụ) đi thẳng DLT. Có script replay từ DLT và cảnh báo khi DLT có message.
- Consumer group: `<service>.<topic>`, ví dụ `inventory-service.inventory-commands`.
- `enable.auto.commit=false`, ack theo từng record **sau khi DB transaction commit**. `auto.offset.reset=earliest`.
- Producer: `acks=all`, `enable.idempotence=true`, `max.in.flight.requests.per.connection=5`.
- Partition: 3 cho non-prod, 6 cho topic saga ở prod. Replication factor: 1 (một broker), 2 (hai broker, tầng burst), 3 với `min.insync.replicas=2` (prod). Retention: events 7 ngày, commands 3 ngày, DLT 14 ngày.
- Broker nhỏ của MSK có giới hạn số partition khuyến nghị, nên giữ số topic và partition ở non-prod ở mức thấp.

### 4.5 Kafka và transaction DB: khác nhau thế nào

| Khía cạnh | Transaction DB | Kafka |
|---|---|---|
| Phạm vi | Atomic trong **một** database | Idempotent producer chỉ chống trùng trong một session producer; "exactly-once" của Kafka chỉ đúng cho read-process-write **bên trong Kafka** |
| Ghi DB + gửi Kafka | Không có transaction chung (bài toán dual-write) | Gửi xong nhưng DB rollback, hoặc DB commit nhưng gửi lỗi |
| Giải pháp | **Outbox**: ghi event vào bảng outbox cùng transaction nghiệp vụ, relay gửi sau, đảm bảo *at-least-once* | **Inbox / idempotent consumer**: lưu `eventId` đã xử lý trong cùng transaction với thay đổi nghiệp vụ, đạt *effectively-once* |

### 4.6 Outbox relay

- Bảng `outbox(id, aggregate_type, aggregate_id, event_type, event_version, topic, partition_key, payload jsonb, headers jsonb, created_at, published_at, attempts)` với partial index trên dòng `published_at IS NULL`.
- Relay poll theo batch (mặc định 100 dòng, mỗi 200 ms), gửi bất đồng bộ rồi đánh dấu `published_at`.
- **Giữ thứ tự theo aggregate**: mặc định mỗi service có **một relay active** chọn bằng `pg_try_advisory_lock`. Khi cần scale, chia outbox thành N bucket theo `hash(aggregate_id) % N`, mỗi bucket một khóa advisory. `SKIP LOCKED` thuần tăng throughput nhưng có thể làm đảo thứ tự của cùng một aggregate, sẽ được đo và so sánh ở Phase 4 và 6.
- Job dọn dẹp xóa dòng đã gửi sau 3 ngày.

---

## 5. Thiết kế Redis

| Use case | Service | Cấu trúc và key | TTL | Vì sao dùng Redis | Khi Redis lỗi |
|---|---|---|---|---|---|
| Cache sản phẩm (cache-aside) | product-service | `product:{id}` (JSON) | 10 phút + jitter | Đọc nhiều, ghi ít, cần độ trễ thấp | Fail-open, đọc thẳng DB |
| Cache danh mục | product-service | `category:tree` | 30 phút | Dữ liệu ít đổi, gần như mọi trang đều dùng | Fail-open |
| Invalidate cache | product-service | Xóa key khi ghi, đồng thời lắng nghe `product.events` | | Tránh dữ liệu cũ | Key tự hết hạn theo TTL |
| Chống cache stampede | product-service | `lock:product:{id}` (single-flight, `SET NX PX`, token riêng) | 5 giây | Chỉ một request nạp lại key nóng | Bỏ qua khóa, chấp nhận tải tăng tạm thời |
| Giỏ hàng | cart-service | `cart:{userId}` (hash: productId → qty + snapshot giá hiển thị) | 7 ngày, gia hạn mỗi lần ghi | Dữ liệu tạm, ghi nhiều, hết hạn tự động | Trả 503 cho cart (đây là nguồn chính) |
| Rate limit chung | gateway | Token bucket bằng Lua script, key theo IP hoặc user | theo cửa sổ | Bộ đếm nguyên tử dùng chung giữa nhiều instance | Fail-open với bộ giới hạn cục bộ (Bucket4j) |
| Rate limit đăng nhập | user-service | Sliding window `rl:login:{ip}:{username}` | 15 phút | Chống brute force | **Fail-closed** nếu vượt ngưỡng cục bộ |
| Denylist refresh token | user-service | `revoked:jti:{jti}` | bằng thời gian sống còn lại | Thu hồi tức thì, tự dọn | Dựa vào bảng `refresh_tokens` trong DB |
| Idempotency nhanh | order-service, payment-service | `idem:{key}` (`SET NX`) | 24 giờ | Chặn gửi trùng sớm, rẻ | Rơi về ràng buộc `UNIQUE` trong DB |

**Nguyên tắc**: Redis **không** là nguồn sự thật cho tồn kho hay đơn hàng. Tính đúng đắn của tồn kho nằm ở DB (mục 6.4). Khóa phân tán chỉ dùng ở chỗ thật sự cần (chống stampede), luôn có TTL và token sở hữu, giải phóng bằng Lua kiểm tra token.

---

## 6. Order Saga (orchestration)

### 6.1 Luồng thành công và hai nhánh lỗi chính

```mermaid
sequenceDiagram
  autonumber
  actor C as Customer
  participant GW as API Gateway
  participant ORD as order-service
  participant K as Kafka
  participant ORC as order-orchestrator
  participant INV as inventory-service
  participant PAY as payment-service
  participant SHP as shipping-service
  participant NTF as notification-service

  C->>GW: POST /orders (Idempotency-Key)
  GW->>ORD: forward (JWT đã xác thực)
  ORD->>ORD: TX: order PENDING + outbox OrderCreated
  ORD-->>C: 202 Accepted (orderId)
  ORD->>K: OrderCreated
  K->>ORC: OrderCreated
  ORC->>ORC: TX: saga STARTED + outbox ReserveInventory
  ORC->>K: ReserveInventory
  K->>INV: ReserveInventory
  INV->>INV: TX: giữ hàng + outbox kết quả

  alt Hết hàng
    INV->>K: InventoryReservationFailed
    K->>ORC: InventoryReservationFailed
    ORC->>K: CancelOrder
    K->>ORD: CancelOrder
    ORD->>K: OrderCancelled
    K->>NTF: OrderCancelled
  else Đủ hàng
    INV->>K: InventoryReserved
    K->>ORC: InventoryReserved
    ORC->>K: RequestPayment
    K->>PAY: RequestPayment

    alt Thanh toán thất bại
      PAY->>K: PaymentFailed
      K->>ORC: PaymentFailed
      ORC->>K: ReleaseInventory
      K->>INV: ReleaseInventory
      INV->>K: InventoryReleased
      K->>ORC: InventoryReleased
      ORC->>K: CancelOrder
    else Thanh toán thành công
      PAY->>K: PaymentSucceeded
      K->>ORC: PaymentSucceeded
      ORC->>K: ConfirmInventory
      K->>INV: ConfirmInventory
      INV->>K: InventoryConfirmed
      K->>ORC: InventoryConfirmed
      ORC->>K: CreateShipment
      K->>SHP: CreateShipment
      SHP->>K: ShipmentCreated
      K->>ORC: ShipmentCreated
      ORC->>K: MarkOrderConfirmed
      K->>ORD: MarkOrderConfirmed
      ORD->>K: OrderConfirmed
      K->>NTF: OrderConfirmed
    end
  end
```

### 6.2 Máy trạng thái

```mermaid
stateDiagram-v2
  [*] --> STARTED
  STARTED --> INVENTORY_RESERVING
  INVENTORY_RESERVING --> PAYMENT_PENDING: InventoryReserved
  INVENTORY_RESERVING --> CANCELLING: ReservationFailed hoặc timeout
  PAYMENT_PENDING --> INVENTORY_CONFIRMING: PaymentSucceeded
  PAYMENT_PENDING --> COMPENSATING_INVENTORY: PaymentFailed hoặc timeout
  INVENTORY_CONFIRMING --> SHIPMENT_CREATING: InventoryConfirmed
  INVENTORY_CONFIRMING --> COMPENSATING_PAYMENT: ConfirmationFailed
  COMPENSATING_PAYMENT --> COMPENSATING_INVENTORY: PaymentRefunded
  COMPENSATING_INVENTORY --> CANCELLING: InventoryReleased
  SHIPMENT_CREATING --> ORDER_CONFIRMING: ShipmentCreated
  SHIPMENT_CREATING --> SHIPMENT_RETRYING: ShipmentFailed
  SHIPMENT_RETRYING --> SHIPMENT_CREATING: hết thời gian backoff
  SHIPMENT_RETRYING --> NEEDS_REVIEW: hết số lần retry
  ORDER_CONFIRMING --> COMPLETED: OrderConfirmed
  CANCELLING --> CANCELLED: OrderCancelled
  COMPLETED --> [*]
  CANCELLED --> [*]
  NEEDS_REVIEW --> [*]
```

### 6.3 Bù trừ, timeout, retry

| Tình huống | Hành động |
|---|---|
| Giữ hàng thất bại | Hủy đơn, không cần bù trừ |
| Thanh toán thất bại hoặc quá hạn | `ReleaseInventory`, rồi hủy đơn |
| Xác nhận trừ kho thất bại (sau khi đã thu tiền) | `RefundPayment`, `ReleaseInventory`, hủy đơn. Hoàn tiền lỗi thì chuyển `NEEDS_REVIEW` kèm cảnh báo đối soát |
| Tạo vận đơn thất bại | Retry backoff lũy tiến tối đa 5 lần. Hết lượt thì `NEEDS_REVIEW`: **đơn giữ nguyên trạng thái đã thanh toán**, admin chọn thử lại hoặc hủy (hoàn tiền, trả kho) |
| Gửi thông báo thất bại | notification-service tự retry bằng retry topic, **không** ảnh hưởng đơn đã xác nhận |

| Bước | Timeout mặc định |
|---|---|
| Giữ hàng | 30 giây |
| Thanh toán | 15 phút (mock provider trả ngay, provider thật có thể chậm) |
| Xác nhận trừ kho | 30 giây |
| Tạo vận đơn | 60 giây mỗi lần thử |

### 6.4 Bền vững, idempotent, phục hồi

- `saga_instance(id, order_id UNIQUE, state, context jsonb, version, deadline_at, retry_count, next_retry_at, created_at, updated_at)` và `saga_step_history(saga_id, step, direction, status, command_id, payload, occurred_at)`.
- Mỗi lần chuyển trạng thái là **một transaction** gồm: cập nhật `saga_instance` + ghi history + ghi outbox command + ghi inbox. Không có trạng thái nào chỉ nằm trong bộ nhớ.
- `commandId = sagaId + ":" + step`. Gửi lại command (retry, restart) mang cùng `commandId`, participant dedupe nên an toàn.
- Event không hợp lệ với trạng thái hiện tại (đến muộn, trùng) bị bỏ qua và ghi log.
- **Phục hồi sau restart**: một scanner định kỳ (5 giây, `FOR UPDATE SKIP LOCKED`) quét `deadline_at` và `next_retry_at` quá hạn rồi gửi lại hoặc bù trừ. Nhiều instance orchestrator chạy song song vẫn an toàn nhờ optimistic locking trên cột `version`.
- **Chống oversell** nằm ở DB của inventory: `UPDATE stock SET available = available - :q, reserved = reserved + :q WHERE product_id = :p AND available >= :q`; đơn nhiều dòng reserve trong một transaction, sắp xếp theo `product_id` để tránh deadlock. Reservation có `expires_at`, job nền trả kho khi hết hạn.

---

## 7. Kiến trúc AWS

```mermaid
flowchart TB
  U["Người dùng"] --> R53["Route 53"]
  R53 --> ALB

  subgraph VPC["VPC (một region)"]
    subgraph PUB["Public subnets"]
      ALB["ALB + ACM (HTTPS)"]
      NAT["NAT Gateway<br/>(chỉ prod)"]
    end
    subgraph APP["Private app subnets"]
      ECS["ECS Fargate: gateway + 9 service<br/>Service Connect / Cloud Map"]
    end
    subgraph DATA["Private data subnets"]
      RDS[("RDS PostgreSQL")]
      REDIS[("ElastiCache Redis")]
      MSK[("MSK Kafka")]
    end
  end

  ALB --> ECS
  ECS --> RDS
  ECS --> REDIS
  ECS --> MSK
  ECS -.-> SM["Secrets Manager + KMS"]
  ECS -.-> CW["CloudWatch Logs, Metrics, Alarms"]
  GH["GitHub Actions (OIDC)"] --> ECR["ECR"] --> ECS
```

- Mỗi service có **ECS Service, Task Definition, image ECR, task role, security group, autoscaling và log group riêng**. Deploy một service không đụng service khác.
- Chỉ ALB nằm trước gateway. Các service nội bộ chỉ nhận traffic từ security group của gateway và các service được phép gọi.
- Service discovery bằng **ECS Service Connect** (hoặc Cloud Map), không dùng Eureka (ADR-006).
- Xác thực MSK bằng **IAM auth**, mỗi task role chỉ có quyền trên topic của mình. Redis dùng auth token + TLS. RDS dùng TLS.

### 7.1 Bốn tầng môi trường (khớp credit)

| Tầng | Chạy ở đâu | Kafka | Redis | DB | Compute | Mạng | Dùng để |
|---|---|---|---|---|---|---|---|
| **local** | docker-compose | 1 broker KRaft | container | 1 Postgres, nhiều DB | JVM/Docker | n/a | Phát triển hằng ngày, Testcontainers |
| **stage-lite** | 1 EC2 (t3.xlarge cho 10 JVM, hoặc chạy bớt service) | container | container | container | docker-compose | Public subnet + SG | Kiểm tra IAM, Secrets, OIDC, deploy |
| **stage-burst** | AWS managed, theo đợt 48-72 giờ | MSK 2 broker nhỏ, IAM auth | 1 node nhỏ | 1 RDS single-AZ | Fargate (có thể Spot) | Public subnet, không NAT | Smoke, load, chaos trên hạ tầng thật |
| **prod** | Thiết kế đầy đủ, **chỉ `terraform plan`/validate** với credit | 3 broker, RF3 | replica + failover | RDS Multi-AZ | Fargate + autoscaling | NAT + VPC endpoints | Tài liệu và module sẵn sàng |

### 7.2 Secrets và khóa (đường dẫn theo đặc tả)

| Đường dẫn | Nội dung | Ai đọc được | Ghi chú |
|---|---|---|---|
| `/app/{env}/{service}/database` | user/password DB của service | Chỉ task role của service đó | Mỗi service user DB riêng, quyền tối thiểu |
| `/app/{env}/security/jwt-signing-key` | Khóa riêng JWT (RS256) | Chỉ user-service | Có `kid`, xoay khóa, giữ khóa cũ cho đến khi token hết hạn |
| `/app/{env}/redis/auth-token` | Token Redis | Các service dùng Redis | |
| `/app/{env}/payment/provider-api-key` | Key nhà cung cấp thanh toán | Chỉ payment-service | Stage dùng key sandbox |
| `/app/{env}/email/smtp-credentials` | Tài khoản email | Chỉ notification-service | |
| SSM `/app/{env}/config/*` | Cấu hình không bí mật (S3 bucket, URL, flag) | Theo service | Miễn phí, chuẩn SecureString khi cần |

- Khóa công khai JWT được phân phối qua **JWKS endpoint** của user-service, gateway và service cache lại. Không cần secret cho khóa công khai.
- MSK dùng IAM auth nên **không có** secret Kafka.
- KMS: mỗi môi trường tối thiểu một CMK cho secrets/RDS/S3 (stage dùng ít khóa để tiết kiệm, prod tách khóa theo mục đích). CloudTrail bật để kiểm toán truy cập secret và khóa.
- Dev, stage, prod dùng **tài khoản/secret tách biệt**, tuyệt đối không dùng lại credential prod.
- Secrets Manager tính phí theo số secret, nên chỉ để thông tin xác thực ở đó, còn cấu hình để ở SSM.

---

## 8. Cấu trúc thư mục

```text
ecommerce-platform/
├── backend/
│   ├── pom.xml                       # parent POM, BOM, plugin versions
│   ├── api-gateway/
│   ├── common/
│   │   ├── common-events/            # envelope, event/command classes, versioning
│   │   ├── common-security/          # JWT filter, RBAC annotations, JWKS client
│   │   ├── common-exception/         # error model, @ControllerAdvice
│   │   ├── common-observability/     # correlation-id, logging, metrics, tracing
│   │   └── common-outbox/            # outbox + inbox + relay + idempotent consumer
│   ├── services/
│   │   ├── user-service/
│   │   ├── product-service/
│   │   ├── inventory-service/
│   │   ├── cart-service/
│   │   ├── order-service/
│   │   ├── payment-service/
│   │   ├── shipping-service/
│   │   └── notification-service/
│   └── orchestrator/
│       └── order-orchestrator/
├── frontend/
│   ├── customer-portal/              # Next.js + TS + Tailwind + TanStack Query
│   └── admin-portal/                 # Next.js + TS + Tailwind + shadcn/ui + Recharts
├── infrastructure/
│   ├── docker/                       # docker-compose phụ, init DB
│   ├── kafka/                        # topic definitions (as code)
│   ├── redis/
│   ├── monitoring/                   # Prometheus, Grafana, dashboards
│   └── terraform/
│       ├── modules/
│       │   ├── vpc/  alb/  ecs/  ecr/  rds/  elasticache/  msk/
│       │   ├── secrets-manager/  kms/  iam/  s3/  monitoring/  github-oidc/
│       └── environments/
│           ├── dev/  staging/  prod/
├── ci-cd/github-actions/             # workflow templates (symlink/copy vào .github/workflows)
├── docs/
│   ├── architecture/  database/  api/  kafka/  saga/  aws/  security/  adr/
├── scripts/                          # destroy-all, replay-dlt, seed, load tests (k6)
├── docker-compose.yml
└── README.md
```

**Mẫu cấu trúc mỗi service** (MVC theo đặc tả, tách cổng/adapter cho phần bên ngoài):

```text
product-service/
├── pom.xml  Dockerfile  README.md
└── src/
    ├── main/
    │   ├── java/com/company/product/
    │   │   ├── ProductApplication.java
    │   │   ├── controller/       # HTTP, validation, không chứa nghiệp vụ
    │   │   ├── service/          # use case, nghiệp vụ, ranh giới transaction
    │   │   ├── repository/       # Spring Data JPA
    │   │   ├── entity/           # mô hình lưu trữ, không lộ ra API
    │   │   ├── dto/request|response/
    │   │   ├── mapper/           # MapStruct
    │   │   ├── event/producer|consumer/
    │   │   ├── infrastructure/   # cache, S3, adapter ngoài (cổng: interface trong service/)
    │   │   ├── security/  config/  exception/  validation/
    │   └── resources/
    │       ├── application.yml  application-dev.yml  application-prod.yml
    │       └── db/migration/
    └── test/                     # unit, integration (Testcontainers), contract
```

Quy tắc: controller không gọi repository, không trả entity ra ngoài, danh sách luôn phân trang và sắp xếp. Với payment và notification, nhà cung cấp bên ngoài đi qua interface (`PaymentProvider`, `EmailSender`) có bản mock và bản thật.

---

## 9. Các quyết định kiến trúc (ADR)

### ADR-001: Monorepo, Maven multi-module cho backend, frontend tách riêng
- **Bối cảnh**: Cần chia sẻ `common-*`, build và test độc lập từng service.
- **Quyết định**: Một repo; parent POM quản lý version; mỗi service build ra JAR và image riêng. CI chỉ build service có thay đổi (path filter).
- **Đánh đổi**: Repo lớn, nhưng đổi lại refactor chung và đồng bộ version dễ hơn. Tách repo có thể làm sau.

### ADR-002: Saga orchestration, command/reply qua Kafka, trạng thái lưu DB
- **Bối cảnh**: Cần bù trừ, timeout, phục hồi. Chuỗi REST đồng bộ không chịu được restart.
- **Quyết định**: Orchestrator riêng, giao tiếp hoàn toàn bất đồng bộ bằng `*.commands` và `*.events`, trạng thái và lịch sử trong `orchestrator_db`.
- **Đánh đổi**: Thêm một service và độ phức tạp, nhưng luồng dễ quan sát, dễ test lỗi, tránh phụ thuộc vòng giữa service.

### ADR-003: Transactional Outbox với relay polling, hoãn Debezium
- **Bối cảnh**: Cần không mất event khi ghi DB và gửi Kafka.
- **Quyết định**: Bảng outbox trong mỗi service, relay polling bằng advisory lock để giữ thứ tự theo aggregate (mục 4.6). Debezium/Kafka Connect chỉ thử ở local.
- **Đánh đổi**: Độ trễ vài trăm ms và tải poll lên DB. Debezium giảm độ trễ nhưng thêm Kafka Connect (tốn credit, thêm vận hành).

### ADR-004: Consumer idempotent bằng inbox table, Redis chỉ là đường nhanh
- **Quyết định**: Dedupe theo `eventId` bằng bảng `inbox` ghi **cùng transaction** với thay đổi nghiệp vụ. Redis `SET NX` có thể chặn trùng sớm nhưng không phải nguồn sự thật.
- **Đánh đổi**: Thêm một lần ghi DB mỗi message, đổi lại đúng đắn kể cả khi Redis mất.

### ADR-005: Tính đúng đắn tồn kho nằm ở DB, không ở Redis lock
- **Quyết định**: Cập nhật nguyên tử có điều kiện, optimistic lock, reservation có hạn. Redis lock không tham gia đường đi chính của tồn kho.
- **Đánh đổi**: Contention nằm ở dòng DB của sản phẩm hot, sẽ được đo bằng k6 ở Phase 6.

### ADR-006: Service discovery bằng ECS Service Connect, bỏ Eureka
- **Bối cảnh**: Đặc tả cho phép discovery server tùy chọn khi chạy trên ECS.
- **Quyết định**: Dùng Service Connect/Cloud Map ở AWS, DNS compose ở local. Giảm một service phải vận hành.
- **Đánh đổi**: Gắn với ECS, nhưng dự án đã chọn ECS.

### ADR-007: Secrets Manager cho credential, SSM cho cấu hình, JWT RS256 + JWKS
- **Quyết định**: Credential và khóa ký ở Secrets Manager (mã hóa bằng KMS), cấu hình không bí mật ở SSM. Khóa ký JWT riêng chỉ user-service đọc; các service lấy khóa công khai qua JWKS; có `kid` để xoay khóa. MSK dùng IAM auth nên không có secret Kafka.
- **Đánh đổi**: Mỗi secret tốn phí nhỏ hằng tháng nên giữ số lượng secret ở mức cần thiết.

### ADR-008: Database per service, gộp instance vật lý ở non-prod
- **Quyết định**: Luôn tách database và credentials theo service. Ở local/stage gộp vào một instance Postgres/RDS. Prod có thể tách instance.
- **Đánh đổi**: Không cách ly tài nguyên ở non-prod (một service nặng có thể làm chậm service khác), nhưng ranh giới dữ liệu và quyền vẫn được thực thi.

### ADR-009: Bốn tầng môi trường theo credit
- **Bối cảnh**: Credit AWS giới hạn, MSK chỉ dùng được ở gói Paid, NAT Gateway và ALB tính phí theo giờ, 10 JVM Spring Boot cần nhiều bộ nhớ.
- **Quyết định**: Bảng 7.1. Phần lớn kiểm chứng ở local, EC2 stage-lite cho tích hợp AWS, MSK/ElastiCache/RDS/Fargate chỉ bật theo đợt và `destroy` ngay, prod chỉ validate bằng `terraform plan`.
- **Đánh đổi**: Không chạy prod thật, nhưng module Terraform vẫn đầy đủ để triển khai khi có ngân sách.

### ADR-010: Spring Cloud Gateway tự host thay cho AWS API Gateway
- **Quyết định**: Gateway chạy trên ECS sau ALB. Tích hợp JWT, RBAC thô, rate limit bằng Redis, propagate correlation-id bằng code, thống nhất giữa local và cloud.
- **Đánh đổi**: Tự vận hành một service, đổi lại một cấu hình duy nhất cho mọi môi trường. AWS API Gateway có thể đặt phía trước sau này (WAF, throttle).

### ADR-011: Phong bì event JSON có version, chưa dùng Schema Registry
- **Quyết định**: JSON, lớp chung trong `common-events`, quy tắc tương thích ở mục 4.3, kiểm thử contract bằng consumer-driven test. Cân nhắc Glue Schema Registry ở Phase 5-8.
- **Đánh đổi**: Không có kiểm tra schema tập trung lúc runtime, bù bằng contract test.

### ADR-012: Hosting frontend dự kiến dùng AWS Amplify Hosting
- **Bối cảnh**: Next.js SSR cần chỗ chạy, thêm hai service Fargate nữa tốn credit.
- **Quyết định**: Dự kiến Amplify Hosting cho cả hai portal, quyết định cuối ở Phase 8. Hai portal gọi API qua domain gateway, CORS cấu hình theo môi trường.

---

## 10. Việc cần duyệt trước Phase 2

1. Danh sách service, ranh giới dữ liệu (mục 2, 3) và việc order-service là chủ sở hữu trạng thái đơn.
2. Thiết kế topic/command/event và quy ước retry/DLT (mục 4).
3. Chiến lược outbox: relay một-active-có-advisory-lock mặc định (mục 4.6).
4. Saga: bảng bù trừ, đặc biệt chính sách khi tạo vận đơn thất bại (`NEEDS_REVIEW`, không tự hoàn tiền).
5. Bốn tầng môi trường và việc prod chỉ ở mức `terraform plan` (ADR-009).

**Các điểm đặc tả đã chốt hướng xử lý (làm theo đề xuất, triển khai ở phase tương ứng)**

- *Audit log toàn hệ thống* (Phase 4-5): mỗi service ghi audit của mình và phát `audit.events` qua outbox; user-service consume và tổng hợp vào `audit_logs` cho Admin Portal.
- *Dashboard thống kê admin* (endpoint ở Phase 3, giao diện ở Phase 8): mỗi service cung cấp endpoint `/admin/stats` (chỉ role admin phù hợp), Admin Portal tự tổng hợp. Read model từ Kafka chỉ thêm khi truy vấn tổng hợp thực sự chậm.
- *Wishlist, review, thông báo*: wishlist ở user-service, review ở product-service (xác minh "đã mua" bằng event `OrderDelivered`), lịch sử thông báo ở notification-service.
