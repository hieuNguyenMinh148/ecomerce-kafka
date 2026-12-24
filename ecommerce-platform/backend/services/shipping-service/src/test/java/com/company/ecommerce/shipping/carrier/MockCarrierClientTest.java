package com.company.ecommerce.shipping.carrier;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MockCarrierClientTest {

    private final MockCarrierClient carrier = new MockCarrierClient();

    private BookingRequest request(UUID orderId, String addressLine) {
        return new BookingRequest(orderId, "An", "0901234567", addressLine, null, null, "HCM", 2);
    }

    @Test
    void ordinaryBookingSucceedsAndIsIdempotentPerOrder() {
        UUID orderId = UUID.randomUUID();

        Booking first = carrier.book(request(orderId, "1 Main St"));
        Booking second = carrier.book(request(orderId, "1 Main St"));

        assertThat(first.trackingNumber()).startsWith("MOCK").isEqualTo(second.trackingNumber());
    }

    @Test
    void failMarkerAlwaysRejects() {
        UUID orderId = UUID.randomUUID();

        assertThatThrownBy(() -> carrier.book(request(orderId, "1 Main St [fail]")))
                .isInstanceOf(CarrierException.class);
        assertThatThrownBy(() -> carrier.book(request(orderId, "1 Main St [fail]")))
                .isInstanceOf(CarrierException.class);
    }

    @Test
    void flakyMarkerFailsTwiceThenSucceeds() {
        UUID orderId = UUID.randomUUID();
        BookingRequest flaky = request(orderId, "1 Main St [flaky]");

        assertThatThrownBy(() -> carrier.book(flaky)).isInstanceOf(CarrierException.class);
        assertThatThrownBy(() -> carrier.book(flaky)).isInstanceOf(CarrierException.class);
        assertThat(carrier.book(flaky).trackingNumber()).startsWith("MOCK");
    }
}
