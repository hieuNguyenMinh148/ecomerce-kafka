package com.company.ecommerce.shipping.dto.response;

import com.company.ecommerce.shipping.entity.ShipmentStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ShipmentResponse(
        UUID id,
        UUID orderId,
        UUID userId,
        ShipmentStatus status,
        String trackingNumber,
        String carrier,
        String recipientName,
        String phone,
        String addressLine,
        String ward,
        String district,
        String province,
        int itemCount,
        LocalDate estimatedDelivery,
        Instant createdAt,
        Instant updatedAt) {
}
