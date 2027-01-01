package com.company.ecommerce.shipping.carrier;

/** The carrier refused or could not be reached; the saga retries the shipment with backoff. */
public class CarrierException extends RuntimeException {

    public CarrierException(String message) {
        super(message);
    }

    public CarrierException(String message, Throwable cause) {
        super(message, cause);
    }
}
