package com.company.ecommerce.cart.client;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** The part of product-service's response that the cart needs (consumer-side contract). */
public record ProductInfo(
        UUID id,
        String sku,
        String name,
        BigDecimal price,
        String currency,
        List<String> images) {
}
