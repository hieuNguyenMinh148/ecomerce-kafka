package com.company.ecommerce.common.events.payload;

import java.math.BigDecimal;
import java.util.UUID;

public record ProductPriceChanged(UUID productId, BigDecimal oldPrice, BigDecimal newPrice, String currency) {
}
