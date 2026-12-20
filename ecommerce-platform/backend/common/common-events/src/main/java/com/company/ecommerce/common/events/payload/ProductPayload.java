package com.company.ecommerce.common.events.payload;

import java.math.BigDecimal;
import java.util.UUID;

/** Used by ProductCreated, ProductUpdated and ProductDeleted. */
public record ProductPayload(
        UUID productId,
        String sku,
        String name,
        BigDecimal price,
        String currency,
        String status,
        UUID categoryId) {
}
