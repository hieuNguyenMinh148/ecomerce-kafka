# Phase 5.3.1: rà soát phân quyền (đọc mã nguồn)

## Đạt
- Mọi endpoint /api/admin/** đều có @PreAuthorize ở method hoặc class.
- Đơn hàng, thanh toán, vận đơn của khách được lọc theo userId; id của người khác trả 404.
- Webhook thanh toán không dùng JWT nhưng kiểm tra chữ ký HMAC trên body gốc.

## Rủi ro còn lại (chưa sửa)
1. Gọi thẳng service sẽ bỏ qua kiểm tra token đã logout (chỉ gateway và user-service kiểm tra). Cần Security Group ở Phase 7.
2. Service cho phép truy cập không cần token vào /actuator/prometheus, /v3/api-docs và swagger-ui. Không được mở cổng service ra Internet; nên tắt Swagger ở prod.
3. Gọi giữa các service chưa có xác thực riêng.

## Chưa rà
CORS của từng service, secret và cấu hình prod, dependency có lỗ hổng, giới hạn dữ liệu đầu vào, log chứa thông tin cá nhân.
