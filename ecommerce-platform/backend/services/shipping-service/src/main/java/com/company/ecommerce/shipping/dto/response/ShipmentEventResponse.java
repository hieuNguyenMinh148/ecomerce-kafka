package com.company.ecommerce.shipping.dto.response;

import com.company.ecommerce.shipping.entity.ShipmentStatus;

import java.time.Instant;

public record ShipmentEventResponse(ShipmentStatus status, String description, String location, Instant createdAt) {
}
