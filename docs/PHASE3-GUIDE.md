# Phase 3: Core microservices (user, product, inventory, cart, order)

## Trạng thái kiểm chứng

Code đã viết nhưng **chưa được compile hay chạy test** (môi trường viết code bị chặn Maven Central và không có Docker).
Đã kiểm tra được: cú pháp Java (qua bước parse của `javac`), XML, YAML, bash. Chưa kiểm tra: biên dịch, MapStruct/Lombok,
unit test, integration test, migration SQL trên PostgreSQL thật, chạy end-to-end. Hãy chạy các lệnh ở mục "Kiểm tra" và gửi lại lỗi.

## Áp dụng gói thay đổi

Gói zip chỉ chứa file **mới** và file **sửa**, đúng đường dẫn trong repo. Giải nén đè lên thư mục gốc của repo.
`MANIFEST.txt` liệt kê từng file kèm nhãn `NEW` hoặc `MODIFIED` (file `MODIFIED` được ghi đè nguyên file).

Các file Phase 2 bị sửa:

| File | Lý do |
|---|---|
| `backend/pom.xml` | Thêm module `services`, thêm springdoc vào dependencyManagement |
| `common-exception/pom.xml` | Thêm `spring-data-commons` (optional) cho `PageResponse` |
| `common-exception/.../GlobalExceptionHandler.java` | **Sửa lỗi**: handler `Exception.class` trước đây nuốt `AccessDeniedException` của `@PreAuthorize` (ra 500 thay vì 403) và các lỗi MVC (404/405 thành 500). Nay kế thừa `ResponseEntityExceptionHandler` và ném lại exception bảo mật |
| `common-security/.../ResourceServerSecurityAutoConfiguration.java` | **Sửa lỗi**: thêm `before = SecurityAutoConfiguration` để chain mặc định của Spring Boot (form login) không thắng chain của mình; thêm `app.security.public-paths` và `public-get-paths` |
| `common-security/.../SecurityUtils.java` | Thêm `requireUserId()` |
| `common-observability/.../ObservabilityAutoConfiguration.java` | `RestClient` tự gửi `X-Correlation-Id` sang service khác |

## Kiểm tra

```bash
# 1. Cài các module common một lần, compile và chạy unit test (không cần Docker)
mvn -f backend/pom.xml -DskipTests install
./scripts/verify.sh

# 2. Integration test (cần Docker): Testcontainers cho outbox và chống oversell
./scripts/verify.sh --with-it

# 3. Chạy end-to-end
./scripts/dev-up.sh                         # Postgres, Redis, Kafka, topic
source scripts/dev-env.sh                   # biến môi trường + khóa JWT dev + mật khẩu admin
./scripts/run-service.sh user-service       # mỗi service một terminal
./scripts/run-service.sh product-service
./scripts/run-service.sh inventory-service
./scripts/run-service.sh cart-service
./scripts/run-service.sh order-service
./scripts/smoke-phase3.sh                   # cần jq; chạy trong shell đã source dev-env.sh
```

Smoke test đi qua: đăng nhập admin, JWKS, tạo danh mục/sản phẩm, cache Redis, tạo stock từ event Kafka, kiểm tra quyền (403),
giỏ hàng, đặt đơn hai lần cùng `Idempotency-Key`, xem đơn, xoay vòng refresh token.

Biến môi trường: mọi service dùng `DB_PASSWORD`, `REDIS_PASSWORD`, `KAFKA_BOOTSTRAP_SERVERS`, `JWT_JWKS_URI`
(thay cho `ORDER_DB_PASSWORD`... trong README Phase 2). Khi deploy, ECS inject cùng tên biến từ Secrets Manager.

## API theo service

| Service (cổng) | Công khai (không cần token) | Cần đăng nhập | Cần quyền (permission) |
|---|---|---|---|
| user (8081) | `POST /api/auth/register, login, refresh, forgot-password, reset-password`; `GET /.well-known/jwks.json` | `POST /api/auth/logout`; `GET, PUT /api/users/me`; `PUT /api/users/me/password`; địa chỉ `/api/users/me/addresses`; wishlist `/api/users/me/wishlist` | `GET /api/admin/users[/{id}]` (`user:read` hoặc `customer:read`); `PATCH .../status` (`user:manage`); `PUT .../roles` (`role:manage`); `GET /api/admin/roles` (`user:read`) |
| product (8082) | `GET /api/products` (lọc `q, categoryId, minPrice, maxPrice, page, size, sort`), `/api/products/{id}`, `/api/products/batch?ids=`, `/api/categories` | | `/api/admin/products` CRUD + `PATCH /{id}/status` (`product:write`); `/api/admin/categories` CRUD (`category:write`) |
| inventory (8083) | `GET /api/inventory/availability?ids=` | | `GET /api/admin/inventory`, `/{id}`, `/{id}/movements`, `/reservations` (`inventory:read`); `POST /{id}/adjust`, `PATCH /{id}/threshold` (`inventory:adjust`) |
| cart (8084) | | `GET/DELETE /api/cart`; `POST /api/cart/items`; `PUT/DELETE /api/cart/items/{productId}` | |
| order (8085) | | `POST /api/orders` (header `Idempotency-Key`, trả 202); `GET /api/orders`; `GET /api/orders/{id}` | `GET /api/admin/orders[/{id}]` (`order:read:any`) |

Swagger UI: `http://localhost:<cổng>/swagger-ui.html` (mỗi service).

Vai trò và quyền được seed trong `user-service/.../V2__seed_roles_permissions.sql`. Token chứa claim `roles` và `permissions`;
mỗi service tự kiểm tra bằng `@PreAuthorize("hasAuthority('...')")` (hằng số trong `Authz`).

## Quyết định thiết kế đáng chú ý

- **JWT RS256 + JWKS**: user-service ký bằng khóa riêng (PKCS#8 PEM từ `JWT_PRIVATE_KEY`), `kid` là thumbprint RFC 7638, các service khác chỉ lấy khóa công khai qua JWKS. Xoay khóa: đặt khóa mới ở `app.jwt.private-key-pem`, đưa khóa công khai cũ vào `app.jwt.additional-public-keys-pem` đến khi token cũ hết hạn.
- **Refresh token**: chuỗi ngẫu nhiên 256 bit, chỉ lưu hash SHA-256; xoay vòng mỗi lần refresh; dùng lại token đã thu hồi sẽ thu hồi toàn bộ phiên của user. Logout đưa `jti` của access token vào denylist Redis (user-service kiểm tra ngay; các service khác kiểm tra ở gateway, Phase 5).
- **Đăng nhập**: chống dò tài khoản (so sánh bcrypt cả khi email không tồn tại, thông báo lỗi chung), giới hạn thử sai theo (IP, email) bằng Redis, có bộ đếm cục bộ dự phòng khi Redis lỗi.
- **Product cache**: cache-aside, TTL có jitter, xóa cache *sau khi commit*, chống cache stampede bằng khóa Redis có token chủ sở hữu và TTL (không bắt buộc cho tính đúng đắn). Redis lỗi thì đọc thẳng DB. Chỉ sản phẩm `ACTIVE` được cache và hiển thị công khai.
- **Inventory**: mỗi thay đổi số lượng là **một câu `UPDATE ... WHERE available >= :qty`** nên không thể oversell dù chạy song song (test: 40 luồng tranh 10 sản phẩm). Reserve nhiều dòng sắp theo `product_id` để tránh deadlock; reserve/release/confirm idempotent theo `orderId`; job dọn reservation hết hạn dùng `FOR UPDATE SKIP LOCKED`.
- **Cart**: chỉ lưu `productId -> quantity` trong Redis; tên và giá lấy từ product-service mỗi lần xem nên không bao giờ lệch giá.
- **Order**: gọi product-service *trước* transaction; đơn, lịch sử trạng thái và outbox `OrderCreated` commit chung; trùng `Idempotency-Key` (kể cả hai request đua nhau) trả về đúng một đơn; đơn của người khác trả 404.
- **Phân trang**: kích thước tối đa 100, chỉ cho sắp xếp theo trường trong whitelist; tìm kiếm dùng truy vấn tham số hóa và escape ký tự `%`, `_`.

## Chưa làm trong Phase 3 (có chủ đích)

| Hạng mục | Làm ở |
|---|---|
| Consumer command của inventory (`inventory.commands`), saga, hủy đơn, admin cập nhật trạng thái đơn | Phase 4 |
| Retry topic và DLT cho Kafka listener (hiện dùng error handler mặc định của Spring Kafka) | Phase 4 |
| `UserRegistered`/`PasswordResetRequested` chưa có consumer (notification-service) | Phase 4 |
| Tính phí vận chuyển thật (hiện phí cố định, cấu hình `app.order.flat-shipping-fee`) | Phase 4 |
| Đánh giá sản phẩm (cần event `OrderDelivered`), upload ảnh lên S3 (hiện nhận URL) | Phase 4 và 7 |
| Kiểm tra denylist token ở gateway, circuit breaker/retry cho `RestClient` | Phase 5 |
| Contract test, test lỗi phân tán, k6 | Phase 6 |
| Dashboard thống kê admin (`/admin/stats`) | cùng các service tương ứng ở Phase 4-5 |

## Cấu trúc mỗi service

```text
<service>/
├── pom.xml  Dockerfile
└── src/main/
    ├── java/com/company/ecommerce/<service>/
    │   ├── controller/ service/ repository/ entity/ dto/{request,response}/ mapper/
    │   ├── event/ config/ security/ exception/ (tùy service)
    └── resources/ application.yml  application-prod.yml  db/migration/
```

Build image (từ thư mục gốc repo): `docker build -f backend/services/user-service/Dockerfile -t user-service .`
