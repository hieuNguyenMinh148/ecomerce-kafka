package com.company.ecommerce.payment.provider;

public record ChargeResult(Outcome outcome, String providerReference, String failureReason) {

    public enum Outcome {
        SUCCESS,
        /** The provider answered definitively: declined. */
        FAILED,
        /** The provider accepted the request but decides later (webhook). */
        PENDING
    }

    public static ChargeResult success(String reference) {
        return new ChargeResult(Outcome.SUCCESS, reference, null);
    }

    public static ChargeResult declined(String reference, String reason) {
        return new ChargeResult(Outcome.FAILED, reference, reason);
    }

    public static ChargeResult pending(String reference) {
        return new ChargeResult(Outcome.PENDING, reference, null);
    }
}
