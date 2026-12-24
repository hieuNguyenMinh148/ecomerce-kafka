package com.company.ecommerce.shipping.carrier;

import java.util.UUID;

/** {@code orderId} doubles as the idempotency key: booking the same order twice must return the same booking. */
public record BookingRequest(
        UUID orderId,
        String recipientName,
        String phone,
        String addressLine,
        String ward,
        String district,
        String province,
        int itemCount) {
}
