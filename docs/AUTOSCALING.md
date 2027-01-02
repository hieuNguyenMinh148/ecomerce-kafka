# Autoscaling (7.3.3) - CHƯA CHẠY LẦN NÀO

api-gateway, product-service, cart-service và order-service tự tăng từ 1 lên tối đa 3 task khi CPU trung bình trên 60%.

- Tắt: thêm `autoscaling_max = 1` vào `terraform.tfvars`.
- Xem: ECS > cluster `ecommerce` > service > Deployments and events.
- Database: lúc tối đa dùng khoảng 60 kết nối, đúng ngưỡng cảnh báo `db-connections`.
- Hạn mức Fargate: lúc thường khoảng 5,75 vCPU, tối đa khoảng 9,75 vCPU. Kiểm tra trong Service Quotas
  ("Fargate On-Demand vCPU resource count"); tài khoản mới có thể thấp hơn.
- Mỗi task thêm đều tính tiền.
- Gateway giới hạn số request theo IP, nên tải từ một máy có thể không đủ làm CPU vượt 60%.
