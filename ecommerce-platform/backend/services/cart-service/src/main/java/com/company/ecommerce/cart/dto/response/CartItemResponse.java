package com.company.ecommerce.cart.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

/** When {@code available} is false the product was removed or deactivated; price fields are zero. */
public record CartItemResponse(
        UUID productId,
        String sku,
        String name,
        String imageUrl,
        BigDecimal unitPrice,
        int quantity,
        BigDecimal lineTotal,
        boolean available) {
}
