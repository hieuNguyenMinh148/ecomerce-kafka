package com.company.ecommerce.common.events;

/** Header / MDC key names shared by every service. */
public final class EventHeaders {

    private EventHeaders() {
    }

    /** HTTP header and Kafka header carrying the correlation id. */
    public static final String CORRELATION_ID = "X-Correlation-Id";

    /** MDC key used by logging and by the outbox to pick up the current correlation id. */
    public static final String MDC_CORRELATION_ID = "correlationId";

    public static final String EVENT_ID = "event-id";
    public static final String EVENT_TYPE = "event-type";
    public static final String EVENT_VERSION = "event-version";
    public static final String SAGA_ID = "saga-id";
}
