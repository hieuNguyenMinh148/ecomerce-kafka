# Phase 5: Bảo mật và độ tin cậy

| Lát | Nội dung | Trạng thái |
|---|---|---|
| **5.1** | **api-gateway**: xác thực JWT, thu hồi token, phân quyền thô, rate limit Redis, CORS, correlation-id, header bảo mật, giới hạn request | **Đã viết, chưa compile, chưa chạy** |
| 5.2 | Resilience (circuit breaker, retry, timeout cho lời gọi service-to-service), tracing xuyên Kafka | Chưa làm |
| 5.3 | Test phân quyền từng service, rà soát bảo mật | Chưa làm |

## Lát 5.1: api-gateway (cổng 8080)

Spring Cloud Gateway (WebFlux, reactive). Module mới `backend/api-gateway`, thêm vào `backend/pom.xml` (file sửa) và `scripts/run-all.sh` (file sửa).

### Việc gateway làm
- **Xác thực JWT** qua JWKS của user-service (`JWT_JWKS_URI`), kiểm tra `iss` (`JWT_ISSUER`, phải bằng `app.jwt.issuer` của user-service).
- **Thu hồi token khi logout**: `RevokedTokenWebFilter` tra khóa Redis `revoked:jti:<jti>` (cùng định dạng với user-service). Đây là chỗ đóng lỗ hổng của Phase 3: các service khác không kiểm tra denylist. Fail-open nếu Redis lỗi.
- **Phân quyền thô**: `/api/admin/**` yêu cầu một trong các vai trò nhân viên (SUPER_ADMIN, ADMIN, PRODUCT_MANAGER, ORDER_MANAGER, INVENTORY_MANAGER, CUSTOMER_SUPPORT, FINANCE_MANAGER). Quyền chi tiết (`product:write`...) vẫn do từng service kiểm tra.
- **Đường công khai**: POST `/api/auth/{register,login,refresh,forgot-password,reset-password}`, POST `/api/payments/webhook/**` (service tự kiểm chữ ký HMAC), GET `/api/products/**`, `/api/categories/**`, `/api/inventory/availability`, `/api/shipping/quote`, `/api/shipping/track/**`. Mọi `/api/**` khác cần token; `/actuator/health` mở, các `/actuator/**` khác bị chặn; đường dẫn lạ bị từ chối.
- **Rate limit (Redis token bucket)**, mỗi route một bucket (khóa gồm route id):

  | Profile | Route | Mỗi giây / burst | Tính theo |
  |---|---|---|---|
  | auth | user-service | 2 / 10 | IP |
  | public | product, inventory, shipping | 30 / 60 | IP |
  | api | cart, order, payment, notification, orchestrator | 20 / 40 | user (hoặc IP nếu chưa đăng nhập) |

  Vượt giới hạn: 429. Redis lỗi thì cho qua.
- **CORS** cho `app.gateway.cors-allowed-origins` (mặc định `http://localhost:3000`, `:3001`), không dùng cookie.
- **Correlation id**: nhận `X-Correlation-Id` hợp lệ hoặc tạo mới, chuyển cho service và trả lại cho client.
- **Header bảo mật** (`SecureHeaders`), **giới hạn request 1 MB**, timeout kết nối 2 giây và phản hồi 15 giây.

### Lưu ý quan trọng khi cấu hình
- `FORWARD_HEADERS_STRATEGY`: để `none` khi chạy local; đặt `framework` **chỉ** khi gateway nằm sau ALB đáng tin (nếu không, client có thể giả `X-Forwarded-For` để chọn bucket rate limit). `application-prod.yml` đã đặt `framework`.
- Các service phải **không** mở cổng ra ngoài; chỉ gateway được tiếp cận từ Internet (Security Group ở Phase 7). Gọi thẳng service là bỏ qua mọi kiểm tra của gateway.
- Tên artifact `spring-cloud-starter-gateway-server-webflux` và tiền tố cấu hình `spring.cloud.gateway.server.webflux.*` là của Spring Cloud 2025.0. Nếu Maven báo không tìm thấy artifact, thử `spring-cloud-starter-gateway` và tiền tố `spring.cloud.gateway.*`.

### Chạy và kiểm tra
```bash
mvn -f backend/pom.xml -DskipTests install
./scripts/verify.sh --with-it           # GatewayIT dùng Redis trong Docker
./scripts/run-all.sh                    # gateway chạy ở cổng 8080 cùng các service
source scripts/dev-env.sh && ./scripts/smoke-gateway.sh
```
`smoke-gateway.sh` kiểm tra: catalog công khai, 401 khi thiếu token, actuator bị ẩn, khách bị 403 ở `/api/admin/**`, admin vào được, correlation id, CORS, **logout làm token bị từ chối ở order-service** (chỉ gateway làm được điều này) và rate limit 429. Chạy script này sau cùng vì nó dùng hết hạn mức đăng nhập của máy trong vài giây.

Test: `CorrelationIdGlobalFilterTest`, `RevokedTokenWebFilterTest`, `RateLimitConfigTest` (unit), `GatewayIT` (11 kịch bản, cần Docker).
Khi gọi qua gateway, client dùng `http://localhost:8080` thay cho từng cổng service.
