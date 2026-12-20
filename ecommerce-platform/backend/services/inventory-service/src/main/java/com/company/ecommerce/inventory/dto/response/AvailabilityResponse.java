package com.company.ecommerce.inventory.dto.response;

import java.util.UUID;

public record AvailabilityResponse(UUID productId, int available) {
}
