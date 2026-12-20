package com.company.ecommerce.inventory.service;

import java.util.UUID;

public record ReservationItem(UUID productId, int quantity) {
}
