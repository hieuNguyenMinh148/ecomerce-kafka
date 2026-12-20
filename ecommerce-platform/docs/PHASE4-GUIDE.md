# Phase 4: Quy trình phân tán (saga, outbox, Kafka retry/DLT)

Phase 4 được chia thành các lát nhỏ để luôn có file giao sớm. Mỗi lát chỉ chứa file mới và file sửa.

| Lát | Nội dung | Trạng thái |
|---|---|---|
| **4.1** | Hợp đồng command/event, Kafka retry + DLT, **order-orchestrator (saga)**, xử lý command của inventory-service và order-service | **Đã viết, chưa compile** |
| 4.2 | payment-service (adapter mock) và shipping-service | Chưa làm |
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
