# Phase 4: Quy trình phân tán (saga, outbox, Kafka retry/DLT)

Phase 4 được chia thành các lát nhỏ để luôn có file giao sớm. Mỗi lát chỉ chứa file mới và file sửa.

| Lát | Nội dung | Trạng thái |
|---|---|---|
| **4.1** | Hợp đồng command/event, Kafka retry + DLT, **order-orchestrator (saga)**, xử lý command của inventory-service và order-service | **Đã viết, chưa compile** |
| **4.2.1** | **payment-service**: adapter provider (mock), webhook có chữ ký, hoàn tiền, khôi phục payment bị kẹt, API admin | **Đã viết, chưa compile** |
| **4.2.2** | **shipping-service**: phí theo tỉnh, tạo vận đơn, theo dõi; order-service lấy phí thật và cập nhật trạng thái theo vận đơn | **Đã viết, chưa compile** |
| **4.3.1** | **notification-service**: e-mail cho đăng ký, đặt lại mật khẩu, đơn hàng, thanh toán, vận chuyển; lịch sử thông báo | **Đã viết, chưa compile** |
| **4.3.2.1** | **Nền cho hủy đơn đã xác nhận**: `RestockInventory` (trả hàng về kho) và `CancelShipment` (hủy vận đơn trước khi lấy hàng) ở inventory-service và shipping-service | **Đã viết, chưa compile** |
| **4.3.2.2** | **Saga hủy đơn** trong orchestrator, API hủy đơn ở order-service, xử lý saga `NEEDS_REVIEW` | **Đã viết, chưa compile** |
| **4.3.2.3** | **Script chạy toàn bộ service và smoke test end-to-end của saga** | **Đã viết, chưa chạy** |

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


---

# Lát 4.2.2: shipping-service (cổng 8087)

Sau 4.2.2, **toàn bộ saga có thể chạy đến `COMPLETED`**: orchestrator, inventory, payment, shipping và order đều đã có mặt.
Cần chạy cả 7 tiến trình: user, product, inventory, order, payment, shipping, order-orchestrator (cart không bắt buộc).

## File sửa so với 4.2.1

| File | Thay đổi |
|---|---|
| `backend/services/pom.xml` | Thêm module `shipping-service` |
| `common-events/.../EventTypes.java` | Thêm `SHIPMENT_STATUS_CHANGED`, `SHIPMENT_DELIVERED`, `ORDER_DELIVERED` |
| `common-events/.../ShippingMessages.java` | Thêm `ShipmentStatusChanged`, `ShipmentDelivered` |
| `common-events/.../OrderMessages.java` | Thêm `OrderDelivered` |
| `order-service/.../OrderLifecycleService.java` | Thêm `markShipped`, `markDelivered` |
| `order-service/.../FlatRateShippingFeeCalculator.java` | Chỉ bật khi `app.order.shipping-fee-mode=flat` |
| `order-service/src/main/resources/application.yml` | `shipping-fee-mode` (mặc định `remote`) và URL shipping-service |
| `scripts/smoke-phase3.sh` | Phí ship giờ khác 0 và saga có thể đổi trạng thái đơn, nên kiểm tra `total = subtotal + shippingFee` và chấp nhận `PENDING` hoặc `CONFIRMED` |

**Thay đổi hành vi quan trọng**: order-service mặc định **gọi shipping-service để tính phí**. Nếu shipping-service không chạy, đặt đơn trả 503 (không đoán phí).
Muốn chạy không cần shipping-service: `ORDER_SHIPPING_FEE_MODE=flat`.

## Phí vận chuyển

Bảng `shipping_rates` theo tỉnh (seed: `default` 30.000, `ho chi minh` 20.000, `ha noi` và `da nang` 25.000; kèm số ngày giao ước tính).
Tên tỉnh được chuẩn hóa (bỏ dấu, chữ thường, bỏ tiền tố "TP.", "Thành phố", "Tỉnh"), nên "TP. Hồ Chí Minh" và "ho chi minh" là một.
Tỉnh không có trong bảng dùng dòng `default`. Đơn có tạm tính từ `app.shipping.free-shipping-threshold` (mặc định 1.000.000) được miễn phí vận chuyển.
Về lâu dài nên dùng ô chọn tỉnh ở giao diện thay cho nhập tự do.

## Adapter hãng vận chuyển

`CarrierClient` là cổng (port); hãng thật (GHN, GHTK, Viettel Post) chỉ cần implement interface, chọn bằng `app.shipping.carrier`.
`MockCarrierClient` quyết định theo **dòng địa chỉ** để thử saga: chứa `[fail]` thì luôn bị từ chối (saga thử lại 5 lần rồi `NEEDS_REVIEW`),
chứa `[flaky]` thì hai lần đầu lỗi, lần thứ ba thành công (kiểm chứng retry với backoff), còn lại thành công.

## Tạo vận đơn

Gọi hãng vận chuyển nằm **ngoài** transaction DB và dùng mã đơn làm khóa idempotent (đặt lại cùng đơn thì trả lại cùng vận đơn).
Hãng từ chối là kết quả bình thường: trả `ShipmentFailed`, saga gửi lệnh mới (lần thử mới, id lệnh mới) sau thời gian chờ tăng dần.
Nếu tiến trình chết sau khi đặt chỗ nhưng trước khi lưu, lần thử sau nhận lại đúng booking cũ và lưu nó.

## Theo dõi và trạng thái đơn

Vòng đời vận đơn: `CREATED -> PICKED_UP -> IN_TRANSIT -> OUT_FOR_DELIVERY -> DELIVERED`, có nhánh `DELIVERY_FAILED -> OUT_FOR_DELIVERY | RETURNED`.
Nhảy bước trả 409. Mỗi bước phát `ShipmentStatusChanged` (và `ShipmentDelivered` khi giao xong).
order-service nghe `shipping.events`: `PICKED_UP` chuyển đơn sang `SHIPPED`, `DELIVERED` chuyển sang `DELIVERED` và phát `OrderDelivered`
(dùng cho đánh giá sản phẩm ở phase sau). Nếu sự kiện đến trước khi saga xác nhận đơn thì bị từ chối có chủ đích để Kafka retry vài giây sau.

## API

| Endpoint | Quyền |
|---|---|
| `GET /api/shipping/quote?province=&subtotal=` | công khai (order-service và trang thanh toán dùng) |
| `GET /api/shipping/track/{trackingNumber}` (chỉ trạng thái và dòng thời gian, không lộ tên, điện thoại, địa chỉ) | công khai |
| `GET /api/shipments/orders/{orderId}` (vận đơn của đơn của chính mình) | đăng nhập |
| `GET /api/admin/shipments` (lọc `status, orderId, from, to`), `/{id}`, `/orders/{orderId}` | `shipping:read` |
| `PATCH /api/admin/shipments/{id}/status` body `{"status":"PICKED_UP","location":"...","description":"..."}` | `shipping:update` |
| `GET /api/admin/shipping/rates`, `PUT /api/admin/shipping/rates` | `shipping:read`, `shipping:update` |

## Chạy thử saga đầy đủ (thủ công)

```bash
source scripts/dev-env.sh
./scripts/run-service.sh shipping-service        # thêm vào các service đã chạy, cùng payment-service và order-orchestrator
./scripts/smoke-phase3.sh                          # đặt đơn qua API
# xem saga của đơn: GET http://localhost:8089/api/admin/sagas/orders/<orderId>   (token admin)  -> COMPLETED
# đơn chuyển CONFIRMED; sau đó admin gọi PATCH /api/admin/shipments/{id}/status lần lượt PICKED_UP, IN_TRANSIT, OUT_FOR_DELIVERY, DELIVERED
```
Các tình huống thử nhanh: địa chỉ có `[flaky]` (retry), địa chỉ có `[fail]` (`NEEDS_REVIEW`), số tiền có phần lẻ `.13` (thanh toán bị từ chối, saga trả kho rồi hủy đơn).

## Chưa làm (chuyển sang 4.3)

Hủy vận đơn (`CancelShipment`) và saga hủy đơn, admin đổi trạng thái đơn và xử lý saga `NEEDS_REVIEW`, notification-service, smoke test tự động toàn bộ saga.
Ở 4.2.2 payment-service và shipping-service chưa có test tích hợp với Kafka thật; kiểm tra bằng unit test và chạy tay như trên.


---

# Lát 4.3.1: notification-service (cổng 8088)

## File sửa so với 4.2.2

Chỉ `backend/services/pom.xml` (thêm module `notification-service`) và tài liệu này. Còn lại là file mới.

## Nguyên tắc: thông báo không bao giờ ảnh hưởng nghiệp vụ

E-mail được gửi **sau khi** đơn, thanh toán hay vận đơn đã thành công. Gửi lỗi chỉ dẫn đến thử lại, không bao giờ rollback đơn đã xác nhận (đúng yêu cầu của saga).
Ba bước giống payment-service: (1) transaction ngắn lưu thông báo và inbox, (2) gửi mail ngoài transaction, (3) transaction ghi kết quả (`SENT` hoặc `FAILED`).
`NotificationRetryJob` (mỗi 30 giây) gửi lại thông báo chưa tới nơi sau 60 giây, tối đa 5 lần, giành quyền bằng một UPDATE nguyên tử nên nhiều instance không gửi trùng.

## Tìm người nhận mà không gọi service khác

| Dữ liệu | Nguồn | Ghi chú |
|---|---|---|
| e-mail và tên của user | event `UserRegistered`, `PasswordResetRequested` | Bảng `recipients` |
| chủ của đơn hàng | event `OrderCreated` | Bảng `order_users`; event thanh toán và vận chuyển chỉ mang `orderId` |

Nếu event đơn hàng đến trước khi `OrderCreated` được xử lý, handler ném lỗi có chủ đích: cả message (kể cả bản ghi inbox) rollback và Kafka gửi lại sau vài giây (retry topic).
User không có e-mail đã biết (đăng ký trước khi notification-service tồn tại) thì thông báo được ghi `SKIPPED`, không gửi, không thử lại.
Hạn chế: đổi e-mail chưa có (user-service chưa hỗ trợ); đổi tên hiển thị không cập nhật vào `recipients`.

## Bí mật không được lưu

E-mail đặt lại mật khẩu chứa token. Nội dung này **không được lưu vào DB** (cột `body` ghi `[content not stored]`, `retryable=false`).
Gửi lỗi thì thông báo ở trạng thái `FAILED` và không thử lại; người dùng chỉ cần bấm "quên mật khẩu" lần nữa. Lịch sử thông báo của khách không bao giờ trả nội dung thư.

## Các loại thông báo

Chào mừng; đặt lại mật khẩu; đơn hàng xác nhận, bị hủy, đã giao; thanh toán thành công, thất bại, đã hoàn tiền; vận đơn được tạo; cập nhật vận chuyển
(chỉ `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERY_FAILED`, các bước giữa chừng không gửi để tránh làm phiền). Nội dung tiếng Việt, mã đơn hiển thị dạng `#1A2B3C4D`.

## Adapter gửi mail

`EmailSender` là cổng; chọn bằng `NOTIFICATION_EMAIL_PROVIDER`:

| Giá trị | Hành vi |
|---|---|
| `log` (mặc định) | Ghi nội dung thư vào log ứng dụng (phát triển, không cần SMTP) |
| `smtp` | Gửi thật qua SMTP, ví dụ endpoint SMTP của Amazon SES. Cấu hình `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` (production lấy từ `/app/<env>/email/smtp-credentials` trong Secrets Manager), `NOTIFICATION_FROM`, `FRONTEND_URL` |

## API

| Endpoint | Quyền |
|---|---|
| `GET /api/notifications` (lịch sử thông báo của chính mình: loại, tiêu đề, trạng thái, thời điểm gửi) | đăng nhập |
| `GET /api/admin/notifications?status=FAILED` (theo dõi gửi lỗi: người nhận, số lần thử, lỗi cuối) | `customer:read` |

## Kiểm tra

```bash
mvn -f backend/pom.xml -DskipTests install && mvn -f backend/pom.xml test
source scripts/dev-env.sh && ./scripts/run-service.sh notification-service
```
Đăng ký một tài khoản mới (hoặc quên mật khẩu) rồi xem log của notification-service: sẽ có dòng `E-MAIL to=... subject=...`.
Unit test: `NotificationServiceTest` (13 kịch bản: từng loại event, chủ đơn chưa biết thì thử lại, người nhận không rõ, gửi lỗi rồi gửi lại, tranh chấp giữa các instance, event trùng, bí mật không lưu) và `EmailTemplatesTest`.


---

# Lát 4.3.2.1: nền cho việc hủy đơn đã xác nhận

Hủy một đơn **đã xác nhận** là một saga đi ngược: hoàn tiền, hủy vận đơn, trả hàng về kho, rồi đánh dấu đơn đã hủy.
Lát này làm hai năng lực mà saga hủy (4.3.2.2) cần ở các service tham gia. Chưa có API hay saga gọi tới chúng, nên chưa quan sát được từ bên ngoài ngoài unit test và integration test.

## File sửa so với 4.3.1

| File | Thay đổi |
|---|---|
| `common-events/.../EventTypes.java` | Thêm `ORDER_CANCELLATION_REQUESTED`, `RESTOCK_INVENTORY`, `INVENTORY_RESTOCKED`, `SHIPMENT_CANCELLED`, `SHIPMENT_CANCELLATION_FAILED` |
| `common-events/.../InventoryMessages.java` | Thêm `RestockInventory`, `InventoryRestocked` |
| `common-events/.../ShippingMessages.java` | Thêm `ShipmentCancelled`, `ShipmentCancellationFailed` |
| `common-events/.../OrderMessages.java` | Thêm `OrderCancellationRequested` |
| `inventory-service/.../ReservationStatus.java`, `MovementType.java` | Thêm `RESTOCKED`, `RESTOCK` |
| `inventory-service/.../InventoryService.java` | Thêm `restock(orderId)` |
| `inventory-service/.../InventoryCommandHandler.java` | Xử lý `RestockInventory` |
| `shipping-service/.../ShipmentStatus.java` | Thêm `CANCELLED` (chỉ saga đặt được, API admin không chuyển tới) |
| `shipping-service/.../CarrierClient.java`, `MockCarrierClient.java` | Thêm `cancel(trackingNumber)`; mock: địa chỉ chứa `[nocancel]` thì hãng từ chối hủy |
| `shipping-service/.../ShipmentService.java` | Thêm `handleCancelShipment` |
| `shipping-service/.../ShippingCommandsListener.java` | Nhận thêm `CancelShipment` |

## Quy tắc trả hàng về kho (`RestockInventory`)

| Reservation của đơn | Hành động |
|---|---|
| `CONFIRMED` (đã trừ kho thật) | Cộng lại vào `available`, đánh dấu `RESTOCKED`, ghi `stock_movements` kiểu `RESTOCK` |
| `RESERVED` (chưa xác nhận) | Giải phóng như `ReleaseInventory` |
| `RELEASED`, `EXPIRED`, `RESTOCKED`, hoặc đơn không có reservation | Không làm gì |

Chạy lại bao nhiêu lần cũng cộng đúng một lần, và luôn trả `InventoryRestocked` (kể cả khi không có gì để trả) để saga không bị kẹt.

## Quy tắc hủy vận đơn (`CancelShipment`)

| Vận đơn của đơn | Hành động | Trả lời |
|---|---|---|
| không có, hoặc đã `CANCELLED` | không làm gì | `ShipmentCancelled` |
| `CREATED` (hãng chưa lấy hàng) | hủy ở hãng rồi đánh dấu `CANCELLED` | `ShipmentCancelled` |
| `PICKED_UP` trở đi | không hủy được | `ShipmentCancellationFailed` (saga sẽ chuyển người xử lý) |
| hãng từ chối hủy | giữ nguyên | `ShipmentCancellationFailed` |

Nếu nhân viên đổi trạng thái vận đơn đúng lúc đang gọi hãng, kết quả được báo thất bại thay vì báo sai là đã hủy.

## Kiểm tra

```bash
mvn -f backend/pom.xml -DskipTests install && mvn -f backend/pom.xml test
./scripts/verify.sh --with-it      # cần Docker: InventoryRestockIT chạy trên PostgreSQL thật
```
Test mới: `InventoryRestockHandlerTest`, `InventoryRestockIT` (3 kịch bản), `ShipmentCancellationTest` (7 kịch bản), `MockCarrierCancelTest`.


---

# Lát 4.3.2.2: hủy đơn và xử lý saga `NEEDS_REVIEW`

## File sửa so với 4.3.2.1

| File | Thay đổi |
|---|---|
| `orchestrator/.../entity/SagaState.java` | Thêm `CANCEL_SHIPMENT`, `CANCEL_REFUND`, `CANCEL_RESTOCK` |
| `orchestrator/.../entity/Saga.java` | Thêm `resumeCount`, `reviewCode` |
| `orchestrator/.../service/SagaService.java` | Nhánh hủy đơn, timeout của nhánh hủy, hai thao tác của nhân viên, mã lý do dừng |
| `orchestrator/.../controller/SagaAdminController.java` | Thêm hai thao tác ghi cho nhân viên |

File mới quan trọng: migration `V2__saga_review_and_resume.sql` (hai cột mới trong `saga_instance`), `OrderCancellationService` và `OrderCancellationController` ở order-service.

## Hủy một đơn đã xác nhận

```text
khách bấm hủy ──POST /api/orders/{id}/cancel──► order-service (kiểm tra luật, ghi lịch sử, outbox)
                                                   │ OrderCancellationRequested (order.events)
                                                   ▼
orchestrator (saga COMPLETED):  CANCEL_SHIPMENT ─► CANCEL_REFUND ─► CANCEL_RESTOCK ─► CANCELLING ─► CANCELLED
                                 CancelShipment      RefundPayment    RestockInventory   CancelOrder   (OrderCancelled)
```
Hoàn tác theo thứ tự ngược: chặn kiện hàng, trả tiền, trả hàng về kho, cuối cùng mới đổi trạng thái đơn. Khách nhận e-mail hủy đơn (notification-service) khi saga xong.

Luật ở order-service:

| Trạng thái đơn | Kết quả |
|---|---|
| `CONFIRMED` | 202, bắt đầu saga hủy |
| `PENDING` | 409: đơn còn đang được xử lý, thử lại sau ít giây |
| `SHIPPED`, `DELIVERED` | 422: đã giao cho hãng vận chuyển, không hủy được |
| `CANCELLED` | 409: đã hủy |
| đơn của người khác | 404 (không lộ sự tồn tại) |

**Khi hãng đã lấy hàng** (`PICKED_UP` trở đi) hoặc hãng từ chối hủy, shipping-service trả `ShipmentCancellationFailed`: saga quay về `COMPLETED`, ghi lý do
`Cancellation rejected: ...` vào lịch sử, **không hoàn tiền**, đơn giữ nguyên. Hạn chế hiện tại: khách chưa được báo tự động khi bị từ chối (chỉ thấy đơn không đổi
và nhân viên thấy trong lịch sử saga); thông báo từ chối là việc nên làm ở phase sau.

Hoàn tiền lỗi trong nhánh hủy: saga dừng ở `NEEDS_REVIEW` mã `REFUND_FAILED` (tiền là thứ không được đoán). Mọi bước hủy quá hạn: `NEEDS_REVIEW` mã `CANCEL_FAILED`.

## Xử lý saga `NEEDS_REVIEW` (nhân viên)

`reviewCode` cho biết vì sao saga dừng: `SHIPMENT_FAILED` (hãng không nhận sau 6 lần thử), `REFUND_FAILED`, `CANCEL_FAILED`, `OTHER`.

| Endpoint (quyền `order:update`) | Dùng khi | Tác dụng |
|---|---|---|
| `POST /api/admin/sagas/orders/{orderId}/retry-shipment` | `SHIPMENT_FAILED`, đã sửa vấn đề với hãng | Bắt đầu lại bước tạo vận đơn với lượt thử mới (id lệnh mới, không đụng hàng lệnh cũ) |
| `POST /api/admin/sagas/orders/{orderId}/cancel` | `SHIPMENT_FAILED`, bỏ đơn | Hoàn tiền, trả hàng về kho, hủy đơn (không có vận đơn nào để hủy) |

Gọi sai lý do dừng hoặc sai trạng thái trả 409. Các mã còn lại (`REFUND_FAILED`, `CANCEL_FAILED`, `OTHER`) cần đối soát tay với bên thanh toán/kho rồi sửa dữ liệu; chưa có thao tác tự động.
Xem danh sách: `GET /api/admin/sagas?state=NEEDS_REVIEW`.

## API mới

| Endpoint | Quyền |
|---|---|
| `POST /api/orders/{id}/cancel` body tùy chọn `{"reason": "..."}` (202) | đăng nhập (chủ đơn) |
| `POST /api/admin/orders/{id}/cancel` | `order:cancel:any` |
| `POST /api/admin/sagas/orders/{orderId}/retry-shipment`, `/cancel` (202) | `order:update` |

## Kiểm tra

```bash
mvn -f backend/pom.xml -DskipTests install && mvn -f backend/pom.xml test
```
Test mới: `SagaCancellationTest` (11 kịch bản: hủy trọn vẹn, hãng từ chối, hoàn tiền lỗi, yêu cầu trùng, timeout, các thao tác của nhân viên) và `OrderCancellationServiceTest` (6 kịch bản).
Chạy tay: đặt đơn, đợi `CONFIRMED`, gọi `POST /api/orders/{id}/cancel`, rồi xem `GET /api/admin/sagas/orders/{orderId}` (đi qua các trạng thái `CANCEL_*` đến `CANCELLED`).
Thử nhánh từ chối: đặt đơn, admin đổi vận đơn sang `PICKED_UP`, rồi hủy.



---

# Lát 4.3.2.3: chạy toàn bộ hệ thống và kiểm thử end-to-end

**Phase 4 đã viết xong.** Chưa phần nào được compile hay chạy thật; smoke test dưới đây chính là cách kiểm chứng toàn bộ một lượt sau khi build xanh.

## Chạy tất cả

```bash
./scripts/dev-up.sh                          # Postgres, Redis, Kafka và topic
mvn -f backend/pom.xml -DskipTests install   # một lần, và sau mỗi lần sửa module common
./scripts/run-all.sh                         # 9 service chạy nền, log trong .logs/<service>.log; chờ đến khi tất cả "up"
source scripts/dev-env.sh                    # (cùng shell) biến môi trường và mật khẩu admin
./scripts/smoke-phase4.sh                    # cần jq
./scripts/stop-all.sh                        # dừng khi xong
```
`run-all.sh` tự nạp `dev-env.sh` cho các tiến trình con. Nếu một service không lên, script in 25 dòng log cuối của service đó.
Mỗi service chạy bằng một JVM (khoảng 400-600 MB): máy cần tối thiểu 8 GB RAM trống. Máy yếu có thể bỏ `cart-service` khỏi danh sách trong `run-all.sh`.

## Smoke test kiểm tra điều gì

| Kịch bản | Đường đi được kiểm chứng |
|---|---|
| **A** đặt đơn rồi hủy | đơn `CONFIRMED`, saga `COMPLETED`, payment `SUCCEEDED`, vận đơn `CREATED`, kho 8 còn 8 và đã trừ; e-mail xác nhận. Hủy: đơn `CANCELLED`, saga `CANCELLED`, payment `REFUNDED`, vận đơn `CANCELLED`, kho về 10; e-mail hủy |
| **B** thẻ bị từ chối | (số tiền lẻ `.13`) payment `FAILED`, kho được trả lại, đơn và saga `CANCELLED`; e-mail thanh toán thất bại |
| **C** giao hàng | `PICKED_UP` làm đơn `SHIPPED`; hủy bị từ chối bằng 422; giao xong đơn `DELIVERED`, e-mail đã giao, tra cứu công khai theo mã vận đơn |
| **D** hãng vận chuyển chập chờn | (địa chỉ có `[flaky]`) saga thử lại hai lần với backoff rồi đơn vẫn `CONFIRMED`, `retryCount = 2` |

Mỗi bước chờ tối đa 30-120 giây và dừng ngay với thông báo "timed out waiting for: ..." nói rõ bước nào kẹt.
Nếu kẹt: xem `GET http://localhost:8089/api/admin/sagas/orders/<orderId>` (trạng thái và lịch sử từng bước của saga), `.logs/<service>.log`, và các topic `*-dlt` trên Kafka UI (`docker compose --profile tools up -d`, cổng 8090).

## Các điểm chưa làm của Phase 4 (ghi nhận)

- Khách chưa được báo tự động khi yêu cầu hủy bị từ chối vì hàng đã giao cho hãng.
- Các lý do dừng `REFUND_FAILED`, `CANCEL_FAILED`, `OTHER` chưa có thao tác tự động cho nhân viên.
- Test tích hợp với Kafka thật chưa có (đã có Testcontainers cho outbox và kho); smoke test thay cho phần đó.
- Admin đổi trạng thái đơn trực tiếp không có chủ đích: trạng thái đơn do saga và vận đơn quyết định; nhân viên tác động qua hủy đơn và qua trạng thái vận đơn.
