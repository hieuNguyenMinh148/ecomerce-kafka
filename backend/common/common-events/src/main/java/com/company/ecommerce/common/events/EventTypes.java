package com.company.ecommerce.common.events;

/** Event and command type names carried in {@link EventEnvelope#eventType()}. */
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
    public static final String ORDER_CONFIRMED = "OrderConfirmed";
    public static final String ORDER_CANCELLED = "OrderCancelled";
    public static final String ORDER_DELIVERED = "OrderDelivered";
    public static final String ORDER_CANCELLATION_REQUESTED = "OrderCancellationRequested";

    // order.commands
    public static final String MARK_ORDER_CONFIRMED = "MarkOrderConfirmed";
    public static final String CANCEL_ORDER = "CancelOrder";

    // inventory.commands
    public static final String RESERVE_INVENTORY = "ReserveInventory";
    public static final String CONFIRM_INVENTORY = "ConfirmInventory";
    public static final String RELEASE_INVENTORY = "ReleaseInventory";
    public static final String RESTOCK_INVENTORY = "RestockInventory";

    // inventory.events
    public static final String INVENTORY_RESERVED = "InventoryReserved";
    public static final String INVENTORY_RESERVATION_FAILED = "InventoryReservationFailed";
    public static final String INVENTORY_CONFIRMED = "InventoryConfirmed";
    public static final String INVENTORY_CONFIRMATION_FAILED = "InventoryConfirmationFailed";
    public static final String INVENTORY_RELEASED = "InventoryReleased";
    public static final String INVENTORY_RESTOCKED = "InventoryRestocked";

    // payment.commands
    public static final String REQUEST_PAYMENT = "RequestPayment";
    public static final String REFUND_PAYMENT = "RefundPayment";

    // payment.events
    public static final String PAYMENT_SUCCEEDED = "PaymentSucceeded";
    public static final String PAYMENT_FAILED = "PaymentFailed";
    public static final String PAYMENT_REFUNDED = "PaymentRefunded";
    public static final String PAYMENT_REFUND_FAILED = "PaymentRefundFailed";

    // shipping.commands
    public static final String CREATE_SHIPMENT = "CreateShipment";
    public static final String CANCEL_SHIPMENT = "CancelShipment";

    // shipping.events
    public static final String SHIPMENT_CREATED = "ShipmentCreated";
    public static final String SHIPMENT_FAILED = "ShipmentFailed";
    public static final String SHIPMENT_CANCELLED = "ShipmentCancelled";
    public static final String SHIPMENT_CANCELLATION_FAILED = "ShipmentCancellationFailed";
    public static final String SHIPMENT_STATUS_CHANGED = "ShipmentStatusChanged";
    public static final String SHIPMENT_DELIVERED = "ShipmentDelivered";
}
