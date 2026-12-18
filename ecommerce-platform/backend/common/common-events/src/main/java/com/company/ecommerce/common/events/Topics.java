package com.company.ecommerce.common.events;

import java.util.List;

/** Kafka topic names (see docs/architecture/PHASE1-ARCHITECTURE.md, section 4). */
public final class Topics {

    private Topics() {
    }

    public static final String ORDER_EVENTS = "order.events";
    public static final String ORDER_COMMANDS = "order.commands";
    public static final String INVENTORY_COMMANDS = "inventory.commands";
    public static final String INVENTORY_EVENTS = "inventory.events";
    public static final String INVENTORY_ALERTS = "inventory.alerts";
    public static final String PAYMENT_COMMANDS = "payment.commands";
    public static final String PAYMENT_EVENTS = "payment.events";
    public static final String SHIPPING_COMMANDS = "shipping.commands";
    public static final String SHIPPING_EVENTS = "shipping.events";
    public static final String PRODUCT_EVENTS = "product.events";
    public static final String USER_EVENTS = "user.events";
    public static final String AUDIT_EVENTS = "audit.events";

    public static final List<String> ALL = List.of(
            ORDER_EVENTS, ORDER_COMMANDS,
            INVENTORY_COMMANDS, INVENTORY_EVENTS, INVENTORY_ALERTS,
            PAYMENT_COMMANDS, PAYMENT_EVENTS,
            SHIPPING_COMMANDS, SHIPPING_EVENTS,
            PRODUCT_EVENTS, USER_EVENTS, AUDIT_EVENTS);

    /** Non-blocking retry topic name, e.g. {@code order.events-retry-0}. */
    public static String retryTopic(String topic, int index) {
        return topic + "-retry-" + index;
    }

    /** Dead letter topic name, e.g. {@code order.events-dlt}. */
    public static String deadLetterTopic(String topic) {
        return topic + "-dlt";
    }
}
