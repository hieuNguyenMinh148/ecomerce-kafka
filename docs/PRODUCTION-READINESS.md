# Rà soát sẵn sàng production (8.3)

**Kết luận: CHƯA sẵn sàng cho production.** Phù hợp để demo ngắn với dữ liệu giả.
Rà bằng cách đọc mã và Terraform; chưa đo trên môi trường chạy thật.

## Bắt buộc sửa trước khi có người dùng thật
| Vấn đề | Hậu quả | Hướng sửa |
|---|---|---|
| Thanh toán và vận chuyển là mock | Không thu tiền, không giao hàng | Tích hợp nhà cung cấp thật, kiểm tra webhook của họ |
| ALB chỉ có HTTP | Mật khẩu và token đi dạng rõ | Tên miền, ACM, listener 443, chuyển hướng 80 |
| RDS `backup_retention_period = 0`, `skip_final_snapshot`, không chống xóa | Mất dữ liệu vĩnh viễn | Bật backup, snapshot cuối, deletion protection, Multi-AZ; thử khôi phục |
| Kafka một container, không có ổ bền | Task khởi động lại là mất message, saga có thể kẹt | MSK, replication factor 3 |
| Redis một container | Mất giỏ hàng và danh sách token đã logout | ElastiCache có replica |
| Terraform state nằm trên máy, chứa mật khẩu | Mất hoặc lộ state | Backend S3 có mã hóa, versioning, khóa |

## Nên sửa
- Bảo mật: service gọi nhau chưa xác thực; gọi thẳng service bỏ qua kiểm tra token đã logout
  (hiện chỉ chặn bằng security group); chưa có WAF. Xem `security/PHASE5.3-REVIEW.md`.
- Sẵn sàng: 1 NAT gateway; các service ngoài nhóm autoscaling chỉ có 1 task.
- Quan sát: tracing đang tắt; chưa có cảnh báo cho message vào topic `-dlt`; log giữ 3 ngày.
- Deploy: chỉ một môi trường `demo`, chưa tách dev/staging/prod; không tự rollback khi bản mới trả lỗi;
  image `latest` bị ghi đè mỗi lần push.
- Cảnh báo `db-connections` (60) có thể kêu khi deploy lúc đang autoscale.

## Chưa rà
Thư viện có lỗ hổng (chờ kết quả `image-scan`), giới hạn dữ liệu đầu vào, log chứa thông tin cá nhân,
tải thực tế, khôi phục sau sự cố.

## Chưa được xác minh bằng cách chạy
- Test tích hợp `*IT` (xem `testing/DOCKER-TESTS.md`), cần job `ci` xanh.
- Triển khai AWS, smoke test, cảnh báo, autoscaling, deploy/rollback, load test.
