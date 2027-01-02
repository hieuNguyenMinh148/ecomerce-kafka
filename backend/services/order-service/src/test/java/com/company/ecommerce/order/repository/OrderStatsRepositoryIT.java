package com.company.ecommerce.order.repository;

import com.company.ecommerce.order.dto.response.OrderStatsResponse;
import com.company.ecommerce.order.entity.OrderStatus;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class OrderStatsRepositoryIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private static void order(JdbcTemplate jdbc, String status, String createdAt, UUID product, int quantity) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, user_id, status, subtotal, total, currency, idempotency_key,
                                    ship_recipient_name, ship_phone, ship_address_line, ship_province, created_at)
                VALUES (?, ?, ?, ?, ?, 'VND', ?, 'A', '0900000000', 'street', 'province', ?)
                """, id, UUID.randomUUID(), status, quantity * 100, quantity * 100, id.toString(),
                OffsetDateTime.parse(createdAt));
        jdbc.update("""
                INSERT INTO order_items (id, order_id, product_id, sku, product_name, unit_price, quantity, line_total)
                VALUES (?, ?, ?, 'SKU', 'Product', 100, ?, ?)
                """, UUID.randomUUID(), id, product, quantity, quantity * 100);
    }

    @Test
    void countsOnlySoldOrdersAsRevenueAndUsesTheLocalDay() {
        var dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        UUID product = UUID.randomUUID();
        // 20:00 UTC is already the next day in Vietnam.
        order(jdbc, "CONFIRMED", "2026-03-01T20:00:00Z", product, 2);
        order(jdbc, "DELIVERED", "2026-03-02T03:00:00Z", product, 1);
        order(jdbc, "CANCELLED", "2026-03-02T04:00:00Z", product, 5);
        order(jdbc, "CONFIRMED", "2026-04-01T00:00:00Z", product, 9); // outside the range

        OrderStatsResponse result = new OrderStatsRepository(jdbc).stats(
                Instant.parse("2026-03-01T00:00:00Z"), Instant.parse("2026-04-01T00:00:00Z"), "Asia/Ho_Chi_Minh");

        assertThat(result.ordersByStatus()).containsEntry(OrderStatus.CANCELLED, 1L)
                .containsEntry(OrderStatus.PENDING, 0L);
        assertThat(result.revenue()).singleElement()
                .satisfies(revenue -> assertThat(revenue.total()).isEqualByComparingTo("300"));
        assertThat(result.daily()).singleElement()
                .satisfies(day -> assertThat(day.day()).isEqualTo(LocalDate.parse("2026-03-02")));
        assertThat(result.topProducts()).singleElement()
                .satisfies(top -> assertThat(top.quantity()).isEqualTo(3));
    }
}
