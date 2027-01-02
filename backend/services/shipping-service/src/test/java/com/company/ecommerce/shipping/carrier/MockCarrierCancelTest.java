package com.company.ecommerce.shipping.carrier;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MockCarrierCancelTest {

    private final MockCarrierClient carrier = new MockCarrierClient();

    private BookingRequest request(String addressLine) {
        return new BookingRequest(UUID.randomUUID(), "An", "0901234567", addressLine, null, null, "HCM", 1);
    }

    @Test
    void ordinaryBookingCanBeCancelledAndCancelIsRepeatable() {
        Booking booking = carrier.book(request("1 Main St"));

        carrier.cancel(booking.trackingNumber());
        carrier.cancel(booking.trackingNumber());
    }

    @Test
    void noCancelMarkerMakesTheCarrierRefuse() {
        Booking booking = carrier.book(request("1 Main St [nocancel]"));

        assertThat(booking.trackingNumber()).startsWith("MOCK");
        assertThatThrownBy(() -> carrier.cancel(booking.trackingNumber())).isInstanceOf(CarrierException.class);
    }
}
