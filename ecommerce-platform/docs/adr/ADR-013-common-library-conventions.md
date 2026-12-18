# ADR-013: Quy ước cho các module `common-*`

## Bối cảnh
Các module dùng chung phải dùng được ngay khi thêm dependency, không ép service viết lại cấu hình, và không kéo theo phụ thuộc không cần thiết.

## Quyết định
1. **Spring Boot auto-configuration** (`META-INF/spring/...AutoConfiguration.imports`) thay cho `@ComponentScan`: service chỉ cần thêm dependency. Mọi bean đều `@ConditionalOnMissingBean` để service ghi đè được.
2. **Không dùng Lombok trong `common-*`** (dùng `record` và Java thuần) để giảm rủi ro cấu hình annotation processor trong thư viện. Service vẫn dùng được Lombok/MapStruct qua parent POM.
3. **Outbox/inbox dùng `JdbcTemplate`**, không dùng JPA entity: tránh việc mỗi service phải khai báo `@EntityScan` cho entity của thư viện.
4. **File YAML mặc định có tên riêng** (`observability-defaults.yml`) và được nạp bằng `spring.config.import`. Nếu đặt tên `application.yml`, file của service sẽ che mất file của thư viện.
5. **Migration của outbox/inbox đóng gói trong jar** ở `db/outbox/V0_1__outbox_inbox.sql`; service nạp bằng `spring.flyway.locations: classpath:db/migration,classpath:db/outbox`.
6. **Hợp đồng event**: mọi event dùng `EventEnvelope`, chuỗi JSON do `EventJson` tạo ra để cấu hình Jackson không lệch giữa các service.

## Đánh đổi
Auto-configuration khó "nhìn thấy" hơn component scan, bù lại bằng tài liệu trong README. Thư viện không dùng Lombok nên dài dòng hơn đôi chút.
