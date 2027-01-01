package com.company.ecommerce.inventory.exception;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;

import java.util.UUID;

/** Thrown when a reservation cannot be satisfied. Rolls back the whole reservation (all or nothing). */
public class InsufficientStockException extends BusinessException {

    private final UUID productId;

    public InsufficientStockException(UUID productId) {
        super(ErrorCode.CONFLICT, "Insufficient stock for product " + productId);
        this.productId = productId;
    }

    public UUID getProductId() {
        return productId;
    }
}
