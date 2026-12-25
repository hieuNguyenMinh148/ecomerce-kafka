package com.company.ecommerce.orchestrator.entity;

/**
 * States of the order saga:
 * <pre>
 * INVENTORY_RESERVING -> PAYMENT_PENDING -> INVENTORY_CONFIRMING -> SHIPMENT_CREATING -> ORDER_CONFIRMING -> COMPLETED
 *                                                                        |  ^
 *                                                              SHIPMENT_RETRYING (backoff)  -> NEEDS_REVIEW
 * failure while ordering:   COMPENSATING_PAYMENT -> COMPENSATING_INVENTORY -> CANCELLING -> CANCELLED
 * cancelling a COMPLETED order:
 *     CANCEL_SHIPMENT -> CANCEL_REFUND -> CANCEL_RESTOCK -> CANCELLING -> CANCELLED
 *        (parcel already with the carrier: back to COMPLETED, cancellation rejected)
 * </pre>
 */
public enum SagaState {
    INVENTORY_RESERVING,
    PAYMENT_PENDING,
    INVENTORY_CONFIRMING,
    SHIPMENT_CREATING,
    SHIPMENT_RETRYING,
    ORDER_CONFIRMING,
    COMPENSATING_PAYMENT,
    COMPENSATING_INVENTORY,
    CANCEL_SHIPMENT,
    CANCEL_REFUND,
    CANCEL_RESTOCK,
    CANCELLING,
    COMPLETED,
    CANCELLED,
    NEEDS_REVIEW;

    /**
     * No automatic transition leaves these states, except that a COMPLETED order can still be cancelled on request
     * and NEEDS_REVIEW waits for a human decision.
     */
    public boolean isFinal() {
        return this == COMPLETED || this == CANCELLED || this == NEEDS_REVIEW;
    }
}
