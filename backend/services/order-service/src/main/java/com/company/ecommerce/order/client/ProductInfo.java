package com.company.ecommerce.order.client;

import java.math.BigDecimal;
import java.util.UUID;

/** The part of product-service's response that order creation needs (consumer-side contract). */
public record ProductInfo(UUID id, String sku, String name, BigDecimal price, String currency) {
}
