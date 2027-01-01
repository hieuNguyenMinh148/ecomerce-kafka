package com.company.ecommerce.inventory.dto.response;

import java.time.Instant;
import java.util.UUID;

public record StockResponse(
        UUID productId,
        String sku,
        int available,
        int reserved,
        int lowStockThreshold,
        boolean lowStock,
        Instant updatedAt) {
}
