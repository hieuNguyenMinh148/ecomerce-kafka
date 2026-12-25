package com.company.ecommerce.shipping.carrier;

/**
 * Port for a delivery carrier (GHN, GHTK, Viettel Post, ...). A real adapter implements this interface and is
 * selected with {@code app.shipping.carrier}. {@link #book} must be idempotent per order id and
 * {@link #cancel} must be idempotent per tracking number.
 */
public interface CarrierClient {

    Booking book(BookingRequest request) throws CarrierException;

    /** Cancels a booking that the carrier has not picked up yet. Throws when the carrier refuses. */
    void cancel(String trackingNumber) throws CarrierException;
}
