# Terraform (CHƯA CHẠY LẦN NÀO)

- `environments/bootstrap/`: cảnh báo ngân sách và kho ECR. Apply một lần, giữ lại.
- `environments/demo/`: môi trường demo. **Tính tiền khi tồn tại**, demo xong phải destroy.

State lưu trên máy (`terraform.tfstate`). Đừng xóa file này khi tài nguyên còn tồn tại, và đừng đưa lên Git.

```powershell
winget install Hashicorp.Terraform Amazon.AWSCLI
aws sts get-caller-identity          # phải đăng nhập được; không dùng access key của root

cd infrastructure\terraform\environments\bootstrap
terraform init
terraform apply -var "alert_email=<email của bạn>"

cd ..\demo
terraform init
terraform plan                       # xem trước, chưa tốn tiền
terraform apply                      # bắt đầu tốn tiền (NAT khoảng 0,06 USD/giờ)
terraform destroy                    # chạy ngay khi xong
```

Lockfile `.terraform.lock.hcl` sinh ra sau `init` thì nên commit.
