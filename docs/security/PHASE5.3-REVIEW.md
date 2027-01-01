# Phase 5.3.1: rà soát phân quyền (đọc mã nguồn)

## Đạt
- Mọi endpoint /api/admin/** đều có @PreAuthorize ở method hoặc class.
- Đơn hàng, thanh toán, vận đơn của khách được lọc theo userId; id của người khác trả 404.
- Webhook thanh toán không dùng JWT nhưng kiểm tra chữ ký HMAC trên body gốc.

## Rủi ro còn lại (chưa sửa)
1. Gọi thẳng service sẽ bỏ qua kiểm tra token đã logout (chỉ gateway và user-service kiểm tra). Cần Security Group ở Phase 7.
2. Service cho phép truy cập không cần token vào /actuator/prometheus, /v3/api-docs và swagger-ui. Không được mở cổng service ra Internet. Swagger/api-docs đã tắt ở profile prod (5.3.3).
3. Gọi giữa các service chưa có xác thực riêng.

## Chưa rà
dependency có lỗ hổng, giới hạn dữ liệu đầu vào, log chứa thông tin cá nhân.

## 5.3.3: cấu hình prod
- CORS của gateway ở prod lấy từ CORS_ALLOWED_ORIGINS; không đặt thì không cho origin nào.
- user-service ở prod không được tự sinh khóa JWT.
- Mật khẩu DB/Redis lấy từ biến môi trường; webhook secret rỗng thì webhook bị từ chối.
- Phải đặt khi deploy: CORS_ALLOWED_ORIGINS, JWT_PRIVATE_KEY, JWT_ISSUER, PAYMENT_WEBHOOK_SECRET, DB_PASSWORD, REDIS_PASSWORD, SPRING_PROFILES_ACTIVE=prod.
- Chưa xử lý: payment và hãng vận chuyển vẫn là bản mock.
