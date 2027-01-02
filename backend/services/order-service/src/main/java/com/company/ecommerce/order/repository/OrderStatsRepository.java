package com.company.ecommerce.order.repository;

import com.company.ecommerce.order.dto.response.OrderStatsResponse;
import com.company.ecommerce.order.entity.OrderStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only aggregates, computed on request. Fine for a small shop; large volumes need a reporting store. */
@Repository
public class OrderStatsRepository {

    private static final String SOLD = "('CONFIRMED', 'SHIPPED', 'DELIVERED')";

    private final JdbcTemplate jdbc;

    public OrderStatsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param zone a region id such as Asia/Ho_Chi_Minh; decides where a day starts */
    public OrderStatsResponse stats(Instant from, Instant to, String zone) {
        OffsetDateTime start = from.atOffset(ZoneOffset.UTC);
        OffsetDateTime end = to.atOffset(ZoneOffset.UTC);

        Map<OrderStatus, Long> byStatus = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            byStatus.put(status, 0L);
        }
        jdbc.query("SELECT status, count(*) AS n FROM orders WHERE created_at >= ? AND created_at < ? GROUP BY status",
                rs -> {
                    byStatus.put(OrderStatus.valueOf(rs.getString("status")), rs.getLong("n"));
                }, start, end);

        List<OrderStatsResponse.Revenue> revenue = jdbc.query("""
                        SELECT currency, count(*) AS n, sum(total) AS amount FROM orders
                        WHERE created_at >= ? AND created_at < ? AND status IN %s
                        GROUP BY currency ORDER BY currency
                        """.formatted(SOLD),
                (rs, row) -> new OrderStatsResponse.Revenue(
                        rs.getString("currency"), rs.getLong("n"), rs.getBigDecimal("amount")),
                start, end);

        List<OrderStatsResponse.Daily> daily = jdbc.query("""
                        SELECT (created_at AT TIME ZONE ?)::date AS day, currency, count(*) AS n, sum(total) AS amount
                        FROM orders
                        WHERE created_at >= ? AND created_at < ? AND status IN %s
                        GROUP BY 1, 2 ORDER BY 1, 2
                        """.formatted(SOLD),
                (rs, row) -> new OrderStatsResponse.Daily(rs.getObject("day", LocalDate.class),
                        rs.getString("currency"), rs.getLong("n"), rs.getBigDecimal("amount")),
                zone, start, end);

        List<OrderStatsResponse.TopProduct> top = jdbc.query("""
                        SELECT i.product_id, max(i.product_name) AS name, o.currency,
                               sum(i.quantity) AS quantity, sum(i.line_total) AS amount
                        FROM order_items i JOIN orders o ON o.id = i.order_id
                        WHERE o.created_at >= ? AND o.created_at < ? AND o.status IN %s
                        GROUP BY i.product_id, o.currency
                        ORDER BY quantity DESC, i.product_id LIMIT 10
                        """.formatted(SOLD),
                (rs, row) -> new OrderStatsResponse.TopProduct(rs.getObject("product_id", UUID.class),
                        rs.getString("name"), rs.getString("currency"),
                        rs.getLong("quantity"), rs.getBigDecimal("amount")),
                start, end);

        return new OrderStatsResponse(from, to, zone, byStatus, revenue, daily, top);
    }
}
