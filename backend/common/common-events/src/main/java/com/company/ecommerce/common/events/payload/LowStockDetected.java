package com.company.ecommerce.common.events.payload;

import java.util.UUID;

public record LowStockDetected(UUID productId, int available, int threshold) {
}
