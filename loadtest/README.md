# Đo tải bằng k6 (CHƯA CHẠY)

Cần: cả hệ thống đang chạy (PostgreSQL, Redis, Kafka và các service). Chỉ chạy trên môi trường local.

PowerShell, tại thư mục gốc (lấy tài khoản admin trong `.env`):

```powershell
winget install k6 --source winget
k6 run -e ADMIN_EMAIL=<email> -e ADMIN_PASSWORD=<mật khẩu> -e DURATION=30s loadtest/shop.js
```

Bỏ `DURATION` để chạy 2 phút. Chỉnh tải bằng `-e BROWSE_RATE=` và `-e ORDER_RATE=`; vượt giới hạn của gateway sẽ nhận 429.

`saga_decision_ms` là thời gian từ lúc đặt đến khi đơn rời PENDING, sai số khoảng 1 giây do hỏi lại mỗi giây.

Ghi kết quả: ngày, cấu hình máy, lệnh chạy, p95 của từng threshold.
