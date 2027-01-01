package com.company.ecommerce.inventory.dto.response;

import com.company.ecommerce.inventory.entity.ReservationStatus;

import java.time.Instant;
import java.util.UUID;

public record ReservationResponse(
        UUID id,
        UUID orderId,
        UUID productId,
        int quantity,
        ReservationStatus status,
        Instant expiresAt,
        Instant createdAt) {
}
