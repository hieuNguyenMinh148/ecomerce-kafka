package com.company.ecommerce.common.events;

/** Event type names carried in {@link EventEnvelope#eventType()}. */
public final class EventTypes {

    private EventTypes() {
    }

    // user.events
    public static final String USER_REGISTERED = "UserRegistered";
    public static final String PASSWORD_RESET_REQUESTED = "PasswordResetRequested";

    // product.events
    public static final String PRODUCT_CREATED = "ProductCreated";
    public static final String PRODUCT_UPDATED = "ProductUpdated";
    public static final String PRODUCT_DELETED = "ProductDeleted";
    public static final String PRICE_CHANGED = "PriceChanged";

    // inventory.alerts
    public static final String LOW_STOCK_DETECTED = "LowStockDetected";

    // order.events
    public static final String ORDER_CREATED = "OrderCreated";
}
