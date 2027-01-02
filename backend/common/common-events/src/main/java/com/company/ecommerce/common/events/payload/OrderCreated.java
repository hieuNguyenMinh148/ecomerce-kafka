package com.company.ecommerce.common.events.payload;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Everything the saga needs to drive the order, so no participant has to call order-service back. */
public record OrderCreated(
        UUID orderId,
        UUID userId,
        String currency,
        BigDecimal total,
        BigDecimal shippingFee,
        List<Item> items,
        ShippingAddress shippingAddress) {

    public record Item(UUID productId, String sku, String name, int quantity, BigDecimal unitPrice) {
    }

    public record ShippingAddress(
            String recipientName,
            String phone,
            String addressLine,
            String ward,
            String district,
            String province) {
    }
}
