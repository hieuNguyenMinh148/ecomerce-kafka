# Phase 4: Quy trình phân tán (saga, outbox, Kafka retry/DLT)

Phase 4 được chia thành các lát nhỏ để luôn có file giao sớm. Mỗi lát chỉ chứa file mới và file sửa.

| Lát | Nội dung | Trạng thái |
|---|---|---|
| **4.1** | Hợp đồng command/event, Kafka retry + DLT, **order-orchestrator (saga)**, xử lý command của inventory-service và order-service | **Đã viết, chưa compile** |
| **4.2.1** | **payment-service**: adapter provider (mock), webhook có chữ ký, hoàn tiền, khôi phục payment bị kẹt, API admin | **Đã viết, chưa compile** |
| 4.2.2 | shipping-service (phí vận chuyển, tạo vận đơn, theo dõi) | Chưa làm |
| 4.3 | notification-service, hủy đơn, admin đổi trạng thái đơn và xử lý saga `NEEDS_REVIEW`, smoke test end-to-end | Chưa làm |

## Trạng thái kiểm chứng

Như hai phase trước: code chưa được compile hay chạy test (môi trường viết code không có Maven Central và Docker).
Đã kiểm tra: cú pháp Java, XML, YAML. Hãy chạy `./scripts/verify.sh` và gửi lại lỗi nếu có.

Lưu ý quan trọng: **saga chưa chạy được end-to-end ở 4.1**, vì payment-service và shipping-service chưa tồn tại (4.2).
Ở 4.1 bạn có thể kiểm chứng: unit test saga, đặt đơn thật đi qua `OrderCreated`, orchestrator tạo saga, inventory giữ hàng
(hoặc từ chối khi hết hàng và đơn bị hủy), rồi saga dừng chờ thanh toán (`PAYMENT_PENDING`) cho đến khi hết hạn và tự bù trừ.

## File sửa so với Phase 3

| File | Thay đổi |
|---|---|
| `backend/pom.xml` | Thêm module `orchestrator` |
| `common-events/.../EventTypes.java` | Thêm tên command/event của saga |
| `common-events/.../payload/OrderCreated.java` | Thêm `shippingFee` và `shippingAddress` (saga cần địa chỉ để tạo vận đơn) |
| `order-service/.../OrderService.java` | Điền các field mới khi phát `OrderCreated` |
| `inventory-service/.../InventoryEventPublisher.java` | Thêm `reply(...)` để trả lời command của saga |
| `inventory-service/.../ProductEventsListener.java` | Thêm retry topic và DLT |

## Luồng saga (command và event)

```text
order.events       OrderCreated ───────────────► orchestrator tạo saga (INVENTORY_RESERVING)
inventory.commands ReserveInventory ◄──────────── orchestrator
inventory.events   InventoryReserved ──────────► PAYMENT_PENDING
payment.commands   RequestPayment ◄───────────── orchestrator            (payment-service: 4.2)
payment.events     PaymentSucceeded ───────────► INVENTORY_CONFIRMING
inventory.commands ConfirmInventory ◄─────────── orchestrator
inventory.events   InventoryConfirmed ─────────► SHIPMENT_CREATING
shipping.commands  CreateShipment ◄───────────── orchestrator            (shipping-service: 4.2)
shipping.events    ShipmentCreated ────────────► ORDER_CONFIRMING
order.commands     MarkOrderConfirmed ◄───────── orchestrator
order.events       OrderConfirmed ─────────────► COMPLETED
```

Bù trừ: hết hàng thì hủy đơn; thanh toán lỗi thì trả kho rồi hủy; xác nhận kho lỗi thì hoàn tiền, trả kho, hủy;
tạo vận đơn lỗi thì thử lại (backoff 5s, 10s, 20s, 40s, 80s, tối đa 5 lần thử lại) rồi `NEEDS_REVIEW` (giữ nguyên trạng thái đã thanh toán, không tự hoàn tiền).

## Các điểm thiết kế đáng chú ý

- **Mọi chuyển trạng thái là một transaction**: cập nhật `saga_instance`, ghi `saga_step_history`, ghi command vào outbox và ghi inbox. Không có gì chỉ nằm trong bộ nhớ.
- **Sai trạng thái thì bỏ qua**: event trùng, đến muộn hay sai thứ tự bị ghi `IGNORED` vào lịch sử, không làm hỏng saga.
- **Thanh toán đến muộn** (sau khi saga đã hủy do timeout) tự động bị hoàn tiền.
- **Phục hồi sau restart**: `SagaTimeoutJob` quét `deadline_at` và `next_retry_at` mỗi 5 giây bằng `FOR UPDATE SKIP LOCKED`, nhiều instance orchestrator chạy song song vẫn an toàn. Event của cùng một đơn đến từ nhiều topic được tuần tự hóa bằng khóa dòng (`PESSIMISTIC_WRITE`).
- **Command có id xác định** (băm của saga, bước, lần thử), nên xử lý lại cùng một event không thể tạo command thứ hai.
- **Inventory trả lời đúng một lần**: nhánh thành công và nhánh thất bại dùng hai transaction riêng, vì thất bại nghiệp vụ phải rollback công việc nhưng vẫn phải phát event "failed". Command gửi lại bị inbox chặn.
- **Retry và DLT**: mọi listener dùng `@RetryableTopic` (4 lần: ngay, 1s, 5s, 25s) với topic `<topic>-retry-0..2` và `<topic>-dlt` (đã được tạo sẵn bởi `infrastructure/kafka/create-topics.sh`). Message không đọc được (JSON hỏng) vào thẳng DLT.

## API mới (orchestrator, cổng 8089)

| Endpoint | Quyền |
|---|---|
| `GET /api/admin/sagas?state=NEEDS_REVIEW&page=0&size=20` | `order:read:any` |
| `GET /api/admin/sagas/orders/{orderId}` (kèm lịch sử từng bước) | `order:read:any` |

## Kiểm tra

```bash
mvn -f backend/pom.xml -DskipTests install
./scripts/verify.sh                 # unit test: SagaServiceTest, InventoryCommandHandlerTest, OrderLifecycleServiceTest...
./scripts/verify.sh --with-it       # cần Docker
./scripts/dev-up.sh && source scripts/dev-env.sh
./scripts/run-service.sh order-orchestrator
```

Xem saga của một đơn: `GET http://localhost:8089/api/admin/sagas/orders/<orderId>` với token admin.
Message lỗi: kiểm tra topic `*-dlt` bằng Kafka UI (`docker compose --profile tools up -d`, cổng 8090).


---

# Lát 4.2.1: payment-service (cổng 8086)

Sau 4.2.1 saga đã có người trả lời `RequestPayment` và `RefundPayment`. Saga chỉ chạy trọn vẹn sau 4.2.2 (shipping).

## File sửa so với 4.1

| File | Thay đổi |
|---|---|
| `backend/services/pom.xml` | Thêm module `payment-service` |
| `scripts/dev-env.sh` | Thêm `PAYMENT_WEBHOOK_SECRET` |

File mới: toàn bộ `backend/services/payment-service/` và `scripts/payment-webhook.sh`.

## Nguyên tắc cốt lõi: tiền không di chuyển bên trong transaction DB

Gọi provider không thể rollback, nên mỗi thao tác tách thành ba bước:

1. Transaction ngắn ghi ý định (payment `PENDING`/`REFUNDING`) và inbox, rồi commit.
2. Gọi provider, kèm **idempotency key = payment id** (gọi lại không thu tiền lần hai).
3. Transaction thứ hai ghi kết quả và event vào outbox.

Nếu tiến trình chết giữa bước 1 và 3, payment kẹt ở `PENDING`/`REFUNDING`. `PaymentRecoveryJob` (mỗi 30 giây) nhận lại các payment quá 60 giây chưa xong,
"giành quyền" bằng một câu UPDATE nguyên tử (hai instance không bao giờ xử lý cùng một payment), rồi gọi lại provider.
Hết số lần thử (mặc định 5) thì payment bị đánh `FAILED` (hoặc `REFUND_FAILED`) và phát event để saga bù trừ thay vì chờ mãi.

## Trạng thái payment

`PENDING -> SUCCEEDED | FAILED`, `SUCCEEDED -> REFUNDING -> REFUNDED | REFUND_FAILED`. Mỗi lần gọi provider được ghi vào `payment_transactions` (lịch sử giao dịch để đối soát).

## Quy tắc hoàn tiền (command `RefundPayment`)

| Payment hiện tại | Hành động |
|---|---|
| không tồn tại, `FAILED`, `REFUNDED` | Trả `PaymentRefunded` ngay (không có gì để hoàn) |
| `SUCCEEDED`, `REFUND_FAILED` | Hoàn tiền qua provider |
| `PENDING` | Trả `PaymentRefundFailed`, saga chuyển `NEEDS_REVIEW` (không đoán khi provider chưa trả lời) |

## Adapter provider

`PaymentProvider` là cổng (port); chọn adapter bằng `app.payment.provider`. Adapter thật (Stripe, VNPay, MoMo) chỉ cần implement interface này.
`MockPaymentProvider` quyết định kết quả theo **số lẻ của số tiền**: `.13` bị từ chối, `.99` ở trạng thái `PENDING` chờ webhook, `.66` hoàn tiền bị từ chối, còn lại thành công.

## Webhook

`POST /api/payments/webhook/mock` không dùng JWT; người gọi được xác thực bằng `X-Signature: sha256=<HMAC-SHA256 của body thô>` với `PAYMENT_WEBHOOK_SECRET`
(so sánh thời gian hằng số, kiểm tra trên đúng các byte nhận được trước khi parse). Gửi lại nhiều lần vẫn an toàn.
Thử nhanh: `./scripts/payment-webhook.sh <providerReference> SUCCEEDED`.

## API

| Endpoint | Quyền |
|---|---|
| `GET /api/payments/orders/{orderId}` (khách xem trạng thái thanh toán đơn của mình, không lộ mã provider) | đăng nhập |
| `GET /api/admin/payments` (lọc `status, orderId, userId, from, to`), `/{id}`, `/orders/{orderId}` | `payment:read` |
| `GET /api/admin/payments/reconciliation?from=&to=` (tổng theo trạng thái để đối chiếu báo cáo của provider) | `payment:read` |
| `POST /api/admin/payments/{id}/refund` body `{"reason": "..."}` (trả 202) | `payment:refund` |

## Cấu hình và secret

| Biến / thuộc tính | Ý nghĩa |
|---|---|
| `app.payment.provider` | `mock` (mặc định) |
| `PAYMENT_WEBHOOK_SECRET` | Khóa HMAC; để trống thì webhook trả 503. Production: `/app/<env>/payment/webhook-secret` trong Secrets Manager |
| `app.payment.max-charge-attempts`, `stale-after`, `recovery-interval-ms` | Chính sách khôi phục |

## Kiểm tra

```bash
mvn -f backend/pom.xml -DskipTests install && ./scripts/verify.sh
source scripts/dev-env.sh && ./scripts/run-service.sh payment-service
```

Unit test: `PaymentServiceTest` (17 kịch bản: thu tiền thành công/bị từ chối/pending/provider không với tới, lệnh trùng, webhook, các nhánh hoàn tiền, khôi phục),
`MockPaymentProviderTest`, `WebhookSignatureVerifierTest`.
