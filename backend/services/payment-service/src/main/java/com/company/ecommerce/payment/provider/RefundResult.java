package com.company.ecommerce.payment.provider;

public record RefundResult(boolean success, String providerReference, String failureReason) {

    public static RefundResult ok(String reference) {
        return new RefundResult(true, reference, null);
    }

    public static RefundResult failed(String reason) {
        return new RefundResult(false, null, reason);
    }
}
