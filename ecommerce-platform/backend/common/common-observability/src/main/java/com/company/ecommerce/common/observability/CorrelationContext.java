package com.company.ecommerce.common.observability;

import com.company.ecommerce.common.events.EventHeaders;
import org.slf4j.MDC;

/** Helper for code paths that are not HTTP requests (Kafka listeners, schedulers). */
public final class CorrelationContext {

    private CorrelationContext() {
    }

    public static String current() {
        return MDC.get(EventHeaders.MDC_CORRELATION_ID);
    }

    /** Puts the id into the MDC until the returned scope is closed. Use in try-with-resources. */
    public static Scope open(String correlationId) {
        String previous = MDC.get(EventHeaders.MDC_CORRELATION_ID);
        if (correlationId != null && !correlationId.isBlank()) {
            MDC.put(EventHeaders.MDC_CORRELATION_ID, correlationId);
        }
        return () -> {
            if (previous == null) {
                MDC.remove(EventHeaders.MDC_CORRELATION_ID);
            } else {
                MDC.put(EventHeaders.MDC_CORRELATION_ID, previous);
            }
        };
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
