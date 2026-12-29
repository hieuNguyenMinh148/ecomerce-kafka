# Việc cần kiểm tra lại khi có Docker

Trạng thái hiện tại: CHƯA XÁC MINH (máy phát triển chưa có Docker).

| Kiểm tra | Module | Nội dung |
|---|---|---|
| OutboxRelayIT | common/common-outbox | Gửi message từ outbox |
| InventoryServiceIT | services/inventory-service | Không bán quá tồn kho, rollback |
| InventoryRestockIT | services/inventory-service | Hoàn kho |
| GatewayIT | api-gateway | Định tuyến, bảo mật, fallback 503 (5.2.3) |
| SagaRestartIT | orchestrator/order-orchestrator | Restart giữa saga (6.2.1) |
| Trace trên Jaeger | toàn hệ thống | Kafka trace (5.2.4), kiểm tra bằng mắt |

Chạy tất cả IT: `mvn -f backend/pom.xml verify "-Dmaven.test.failure.ignore=true"` rồi đọc các dòng [ERROR].

Khi chưa có Docker: `mvn -f backend/pom.xml test` (chỉ chạy unit test, không chạy *IT).
