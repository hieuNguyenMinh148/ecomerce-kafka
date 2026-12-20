package com.company.ecommerce.payment.provider;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Deterministic fake gateway for development and tests. The cents of the amount choose the outcome:
 * {@code .13} is declined, {@code .99} stays pending until the webhook confirms it, anything else succeeds.
 * Refunds succeed, except for amounts whose cents are {@code .66}.
 */
@Component
@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockPaymentProvider implements PaymentProvider {

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public ChargeResult charge(ChargeRequest request) {
        String reference = "mock_ch_" + request.paymentId();
        return switch (cents(request.amount())) {
            case 13 -> ChargeResult.declined(reference, "Card declined (mock)");
            case 99 -> ChargeResult.pending(reference);
            default -> ChargeResult.success(reference);
        };
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        if (cents(request.amount()) == 66) {
            return RefundResult.failed("Refund rejected (mock)");
        }
        return RefundResult.ok("mock_rf_" + UUID.nameUUIDFromBytes(request.idempotencyKey().getBytes()));
    }

    private static int cents(BigDecimal amount) {
        return amount.remainder(BigDecimal.ONE).movePointRight(2).abs().intValue();
    }
}
