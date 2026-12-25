package com.company.ecommerce.shipping.entity;

import java.util.Set;

public enum ShipmentStatus {
    CREATED,
    PICKED_UP,
    IN_TRANSIT,
    OUT_FOR_DELIVERY,
    DELIVERED,
    DELIVERY_FAILED,
    RETURNED,
    /** Stopped before pickup because the order was cancelled. Set only by the cancellation saga. */
    CANCELLED;

    /** Allowed next steps by staff. DELIVERED, RETURNED and CANCELLED are final. */
    public Set<ShipmentStatus> allowedNext() {
        return switch (this) {
            case CREATED -> Set.of(PICKED_UP);
            case PICKED_UP -> Set.of(IN_TRANSIT);
            case IN_TRANSIT -> Set.of(OUT_FOR_DELIVERY, DELIVERY_FAILED);
            case OUT_FOR_DELIVERY -> Set.of(DELIVERED, DELIVERY_FAILED);
            case DELIVERY_FAILED -> Set.of(OUT_FOR_DELIVERY, RETURNED);
            case DELIVERED, RETURNED, CANCELLED -> Set.of();
        };
    }

    public boolean canTransitionTo(ShipmentStatus next) {
        return allowedNext().contains(next);
    }
}
