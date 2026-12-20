package com.company.ecommerce.product.dto.response;

import com.company.ecommerce.product.entity.ProductStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProductResponse(
        UUID id,
        String sku,
        String name,
        String description,
        BigDecimal price,
        String currency,
        UUID categoryId,
        ProductStatus status,
        List<String> images,
        Instant createdAt,
        Instant updatedAt) {
}
