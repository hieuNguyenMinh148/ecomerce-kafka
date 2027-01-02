# Chạy demo trên AWS (CHƯA CHẠY LẦN NÀO)

Cần: Terraform 1.6+, AWS CLI đã đăng nhập (không dùng access key của root), repo GitHub. Không cần Docker.
Lệnh chạy tại thư mục gốc. Tài nguyên demo **tính tiền cho đến khi xóa xong**.

## Chuẩn bị một lần
1. `terraform -chdir=infrastructure/terraform/environments/bootstrap init`
2. `terraform -chdir=infrastructure/terraform/environments/bootstrap apply -var "alert_email=<email>"`
3. Đẩy mã lên nhánh `main`, chạy workflow `push-images`, chép giá trị `sub` mà job `subject` in ra.
4. Chạy lại lệnh bước 2, thêm `-var "github_subject=<sub>"`.
5. GitHub: đặt biến `AWS_ROLE_ARN` (output `push_role_arn`). Phần deploy xem `../DEPLOY.md`.
6. Tạo `infrastructure/terraform/environments/demo/terraform.tfvars`:

       allowed_cidr = "<IP công cộng của bạn>/32"
       admin_email  = "<email quản trị>"
       alarm_email  = "<email nhận cảnh báo, có thể bỏ>"

## Mỗi lần demo
1. Chạy `push-images`, đợi xanh.
2. `.\scripts\demo-up.ps1` (gõ `yes` khi được hỏi), đợi vài phút.
3. `terraform -chdir=infrastructure/terraform/environments/demo output -raw admin_password`
4. `.\scripts\smoke-aws.ps1 -BaseUrl <output url> -AdminEmail <email quản trị>`
5. **`.\scripts\demo-down.ps1`**, kể cả khi có lỗi. Kiểm tra Billing ngày hôm sau.

## Khi lỗi
| Hiện tượng | Kiểm tra |
|---|---|
| `demo-up` báo không có image | `push-images` chưa xanh |
| URL không phản hồi | IP của bạn đã đổi: sửa `allowed_cidr` rồi `apply -var app_count=1` |
| 503 từ ALB | Service đang khởi động; sau 10 phút xem ECS > Events và log `/ecommerce/demo` |
| Task dừng liên tục | Lý do ở ECS > task đã dừng; thường là secret, database hoặc thiếu RAM |
| `db-init` hoặc `topic-init` lỗi | Log stream cùng tên |
| Không đủ vCPU | Tăng hạn mức Fargate, hoặc `autoscaling_max = 1` |
| `destroy` lỗi giữa chừng | Chạy lại `demo-down.ps1` cho đến khi xong |
