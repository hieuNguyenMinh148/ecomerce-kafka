package com.company.ecommerce.payment.provider;

/**
 * Port for a payment gateway. Real adapters (Stripe, VNPay, MoMo) implement this interface and are selected with
 * {@code app.payment.provider}; nothing else in the service changes.
 *
 * <p>Contract: both operations must be idempotent for the same {@code idempotencyKey}. Implementations throw a
 * runtime exception only for "could not reach / unknown outcome"; a decline is a normal {@link ChargeResult}.</p>
 */
public interface PaymentProvider {

    /** Short name stored with each payment, for example "mock" or "stripe". */
    String name();

    ChargeResult charge(ChargeRequest request);

    RefundResult refund(RefundRequest request);
}
