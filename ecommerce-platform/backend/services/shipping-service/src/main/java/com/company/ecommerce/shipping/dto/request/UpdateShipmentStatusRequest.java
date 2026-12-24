package com.company.ecommerce.shipping.dto.request;

import com.company.ecommerce.shipping.entity.ShipmentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateShipmentStatusRequest(
        @NotNull ShipmentStatus status,
        @Size(max = 150) String location,
        @Size(max = 255) String description) {
}
