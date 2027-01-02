# ADR-014: Xác thực giữa các service bằng cô lập mạng

Trạng thái: đã chấp nhận. Áp dụng ở Phase 7 (chưa triển khai).

## Bối cảnh
Service gọi nhau bằng HTTP, chưa có danh tính riêng cho service.

## Quyết định
Chọn A: chỉ chặn bằng mạng. ECS task nằm trong private subnet, không có IP công khai. Chỉ ALB mở ra Internet và chỉ chuyển vào api-gateway. Mỗi thành phần có Security Group riêng; inbound chỉ cho phép từ Security Group trong bảng, không dùng dải CIDR.

## Luật inbound

| Đích | Cổng | Cho phép từ |
|---|---|---|
| ALB | 443 | Internet |
| api-gateway | 8080 | ALB |
| user-service | 8081 | gateway và mọi service (lấy JWKS) |
| product-service | 8082 | gateway, cart, order |
| inventory-service | 8083 | gateway |
| cart-service | 8084 | gateway |
| order-service | 8085 | gateway |
| payment-service | 8086 | gateway |
| shipping-service | 8087 | gateway, order |
| notification-service | 8088 | gateway |
| order-orchestrator | 8089 | gateway |
| PostgreSQL | 5432 | user, product, inventory, order, payment, shipping, notification, orchestrator |
| Redis | 6379 | gateway, user, product, cart |
| Kafka | theo broker | user, product, inventory, order, payment, shipping, notification, orchestrator |

Chiều đi cần thêm khi dựng hạ tầng: SMTP (notification), nơi nhận trace OTLP, Secrets Manager, ECR, CloudWatch. Nếu có Prometheus, mở thêm cổng service cho riêng Security Group của nó.

## Hệ quả và rủi ro chấp nhận
- Một task bị chiếm quyền gọi được mọi đích mà Security Group của nó cho phép.
- Gọi thẳng service bỏ qua kiểm tra token đã logout và rate limit của gateway.
- Lưu lượng nội bộ là HTTP không mã hóa.

## Nâng cấp sang B (xác thực bằng danh tính service)
Xem xét khi: có nhiều nhóm cùng triển khai, có yêu cầu tuân thủ, hoặc mạng được dùng chung với hệ thống khác. Hướng ứng viên: token service (client credentials) hoặc VPC Lattice với IAM. Vẫn giữ Security Group khi thêm B.
