package com.company.ecommerce.order.dto.response;

import com.company.ecommerce.order.entity.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Orders created in [from, to). Revenue counts CONFIRMED, SHIPPED and DELIVERED orders, including the shipping fee.
 * Days without revenue are absent from {@code daily}.
 */
public record OrderStatsResponse(Instant from, Instant to, String zone,
                                 Map<OrderStatus, Long> ordersByStatus,
                                 List<Revenue> revenue,
                                 List<Daily> daily,
                                 List<TopProduct> topProducts) {

    public record Revenue(String currency, long orders, BigDecimal total) {
    }

    public record Daily(LocalDate day, String currency, long orders, BigDecimal total) {
    }

    /** {@code amount} is the item total without shipping. */
    public record TopProduct(UUID productId, String productName, String currency, long quantity, BigDecimal amount) {
    }
}
