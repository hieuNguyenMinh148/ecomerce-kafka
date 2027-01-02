package com.company.ecommerce.common.events.payload;

import java.util.List;
import java.util.UUID;

/** Commands to and events from inventory-service (topics inventory.commands / inventory.events). */
public final class InventoryMessages {

    private InventoryMessages() {
    }

    public record Item(UUID productId, int quantity) {
    }

    // commands
    public record ReserveInventory(UUID orderId, List<Item> items) {
    }

    public record ConfirmInventory(UUID orderId) {
    }

    public record ReleaseInventory(UUID orderId, String reason) {
    }

    /** Puts the goods of a cancelled, already confirmed order back on the shelf. */
    public record RestockInventory(UUID orderId, String reason) {
    }

    // events
    public record InventoryReserved(UUID orderId) {
    }

    public record InventoryReservationFailed(UUID orderId, UUID productId, String reason) {
    }

    public record InventoryConfirmed(UUID orderId) {
    }

    public record InventoryConfirmationFailed(UUID orderId, String reason) {
    }

    public record InventoryReleased(UUID orderId) {
    }

    public record InventoryRestocked(UUID orderId) {
    }
}
