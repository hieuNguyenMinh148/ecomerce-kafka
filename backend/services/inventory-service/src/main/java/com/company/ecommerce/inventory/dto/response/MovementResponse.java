package com.company.ecommerce.inventory.dto.response;

import com.company.ecommerce.inventory.entity.MovementType;

import java.time.Instant;

public record MovementResponse(
        Long id,
        MovementType type,
        int availableDelta,
        int reservedDelta,
        String reference,
        String reason,
        String actor,
        Instant createdAt) {
}
