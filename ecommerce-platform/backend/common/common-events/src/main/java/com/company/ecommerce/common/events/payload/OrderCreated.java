package com.company.ecommerce.common.events.payload;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record OrderCreated(
        UUID orderId,
        UUID userId,
        String currency,
        BigDecimal total,
        List<Item> items) {

    public record Item(UUID productId, String sku, String name, int quantity, BigDecimal unitPrice) {
    }
}
