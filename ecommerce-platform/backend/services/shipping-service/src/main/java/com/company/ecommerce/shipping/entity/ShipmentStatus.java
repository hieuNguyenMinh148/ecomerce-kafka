package com.company.ecommerce.shipping.entity;

import java.util.Set;

public enum ShipmentStatus {
    CREATED,
    PICKED_UP,
    IN_TRANSIT,
    OUT_FOR_DELIVERY,
    DELIVERED,
    DELIVERY_FAILED,
    RETURNED;

    /** Allowed next steps. DELIVERED and RETURNED are final. */
    public Set<ShipmentStatus> allowedNext() {
        return switch (this) {
            case CREATED -> Set.of(PICKED_UP);
            case PICKED_UP -> Set.of(IN_TRANSIT);
            case IN_TRANSIT -> Set.of(OUT_FOR_DELIVERY, DELIVERY_FAILED);
            case OUT_FOR_DELIVERY -> Set.of(DELIVERED, DELIVERY_FAILED);
            case DELIVERY_FAILED -> Set.of(OUT_FOR_DELIVERY, RETURNED);
            case DELIVERED, RETURNED -> Set.of();
        };
    }

    public boolean canTransitionTo(ShipmentStatus next) {
        return allowedNext().contains(next);
    }
}
