# Deploy và rollback (8.2) - CHƯA CHẠY LẦN NÀO

## Chuẩn bị một lần
1. `terraform apply` trong `environments/bootstrap` với đủ `alert_email` và `github_subject` như lần trước.
2. GitHub > Settings > Environments: tạo environment `demo`, giới hạn nhánh `main`. Nếu gói GitHub hỗ trợ,
   bật "Required reviewers" để phải duyệt mới deploy.
3. Settings > Secrets and variables > Actions > Variables: `AWS_DEPLOY_ROLE_ARN` = output `deploy_role_arn`.
4. Môi trường demo đang chạy thì `terraform apply -var app_count=1` để bật circuit breaker.

## Deploy
Chạy `push-images`, sau đó chạy `deploy` trên cùng commit.

## Rollback
- Tự động: task của bản mới liên tục hỏng thì ECS quay về bản cũ, workflow báo đỏ.
- Bằng tay: chạy `deploy` với `image_tag` là commit SHA cũ. ECR chỉ giữ 3 image gần nhất.

## Giới hạn
- Task chạy được nhưng trả lỗi thì không tự rollback: sau deploy hãy chạy `scripts/smoke-aws.ps1`.
- Flyway không lùi schema. Migration phải để bản cũ vẫn chạy được.
- `terraform apply` sau đó sẽ đưa service về image tag `latest`.
