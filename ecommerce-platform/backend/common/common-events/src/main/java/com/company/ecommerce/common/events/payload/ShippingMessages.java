package com.company.ecommerce.common.events.payload;

import java.util.List;
import java.util.UUID;

/** Commands to and events from shipping-service (topics shipping.commands / shipping.events). */
public final class ShippingMessages {

    private ShippingMessages() {
    }

    // commands
    public record CreateShipment(UUID orderId,
                                 UUID userId,
                                 OrderCreated.ShippingAddress address,
                                 List<OrderCreated.Item> items) {
    }

    public record CancelShipment(UUID orderId, String reason) {
    }

    // events
    public record ShipmentCreated(UUID orderId, UUID shipmentId, String trackingNumber) {
    }

    public record ShipmentFailed(UUID orderId, String reason) {
    }

    /** Every tracking step (picked up, in transit, ...). {@code status} is the ShipmentStatus name. */
    public record ShipmentStatusChanged(UUID orderId, UUID shipmentId, String trackingNumber, String status,
                                        String description) {
    }

    public record ShipmentDelivered(UUID orderId, UUID shipmentId, String trackingNumber) {
    }
}
