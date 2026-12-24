package com.company.ecommerce.shipping.carrier;

/**
 * Port for a delivery carrier (GHN, GHTK, Viettel Post, ...). A real adapter implements this interface and is
 * selected with {@code app.shipping.carrier}. {@link #book} must be idempotent per order id.
 */
public interface CarrierClient {

    Booking book(BookingRequest request) throws CarrierException;
}
