package com.company.ecommerce.shipping.carrier;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fake carrier for development. The address line steers the outcome so the saga's retry logic can be exercised:
 * <ul>
 *   <li>contains {@code [fail]}: every booking is rejected (the saga ends in NEEDS_REVIEW);</li>
 *   <li>contains {@code [flaky]}: the first two attempts for an order fail, the third succeeds;</li>
 *   <li>anything else: success. The tracking number is derived from the order id (idempotent).</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(prefix = "app.shipping", name = "carrier", havingValue = "mock", matchIfMissing = true)
public class MockCarrierClient implements CarrierClient {

    private static final int FLAKY_FAILURES = 2;

    private final Map<UUID, Integer> flakyFailures = new ConcurrentHashMap<>();

    @Override
    public Booking book(BookingRequest request) {
        String line = request.addressLine() == null ? "" : request.addressLine().toLowerCase();
        if (line.contains("[fail]")) {
            throw new CarrierException("Carrier rejected the address (mock)");
        }
        if (line.contains("[flaky]")
                && flakyFailures.merge(request.orderId(), 1, Integer::sum) <= FLAKY_FAILURES) {
            throw new CarrierException("Carrier temporarily unavailable (mock)");
        }
        String tracking = "MOCK" + request.orderId().toString().replace("-", "").substring(0, 12).toUpperCase();
        return new Booking("mock", tracking);
    }
}
