# Cảnh báo CloudWatch (7.3.2) - CHƯA CHẠY LẦN NÀO

## Bật email
Thêm vào `infrastructure/terraform/environments/demo/terraform.tfvars`:

    alarm_email = "ban@example.com"

Mỗi lần `demo-up`, AWS gửi thư "Subscription Confirmation": phải bấm xác nhận thì mới nhận cảnh báo.
Lúc mới khởi động, cảnh báo `*-down` có thể đỏ rồi tự chuyển OK.

## Khi có cảnh báo
Log nằm trong log group `/ecommerce/demo`, mỗi service một tiền tố stream.

| Cảnh báo | Nghĩa là | Việc cần làm |
|---|---|---|
| `<service>-down` | Không có task nào chạy 5 phút | ECS > service > Events, xem lý do task dừng |
| `<service>-memory` | RAM trên 85% | Xem log OutOfMemory, tăng `memory` của task |
| `alb-target-5xx`, `alb-own-5xx` | Nhiều lỗi 5xx | Xem log api-gateway |
| `alb-slow-p95` | p95 trên 2 giây | Xem CPU service và database |
| `gateway-unhealthy` | ALB thấy gateway không khỏe | Xem `/actuator/health` và log gateway |
| `db-*` | CPU, kết nối hoặc dung lượng database | RDS > Monitoring |
| `saga-needs-review` | Có đơn cần người quyết định | `GET /api/admin/sagas` |
| `late-refund-failed` | Hoàn tiền muộn thất bại | Đối soát thủ công theo order id trong log |
| `order-needs-action` | Đơn đã hủy nhưng hãng vẫn lấy/giao hàng | Liên hệ hãng vận chuyển |
| `outbox-publish-fail` | Không gửi được event lên Kafka | Kiểm tra service kafka |
| `unexpected-error` | Từ 5 lỗi không lường trước trong 5 phút | Tìm "Unexpected error" trong log |

Chi phí: khoảng 36 cảnh báo, cỡ 0,10 USD mỗi cảnh báo mỗi tháng, tính theo thời gian tồn tại.
