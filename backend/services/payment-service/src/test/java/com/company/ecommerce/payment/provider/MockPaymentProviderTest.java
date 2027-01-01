package com.company.ecommerce.payment.provider;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MockPaymentProviderTest {

    private final MockPaymentProvider provider = new MockPaymentProvider();

    private ChargeRequest charge(String amount) {
        UUID id = UUID.randomUUID();
        return new ChargeRequest(id, UUID.randomUUID(), new BigDecimal(amount), "VND", id.toString());
    }

    @Test
    void ordinaryAmountsSucceed() {
        assertThat(provider.charge(charge("500000")).outcome()).isEqualTo(ChargeResult.Outcome.SUCCESS);
    }

    @Test
    void centsChooseTheOutcome() {
        assertThat(provider.charge(charge("100.13")).outcome()).isEqualTo(ChargeResult.Outcome.FAILED);
        assertThat(provider.charge(charge("100.99")).outcome()).isEqualTo(ChargeResult.Outcome.PENDING);
    }

    @Test
    void sameIdempotencyKeyGivesTheSameReference() {
        ChargeRequest request = charge("500000");
        assertThat(provider.charge(request).providerReference())
                .isEqualTo(provider.charge(request).providerReference());
    }

    @Test
    void refundsSucceedExceptForTheRejectedAmount() {
        RefundRequest ok = new RefundRequest(UUID.randomUUID(), "ref", new BigDecimal("500000"), "VND", "k1", "r");
        RefundRequest rejected = new RefundRequest(UUID.randomUUID(), "ref", new BigDecimal("10.66"), "VND", "k2", "r");

        assertThat(provider.refund(ok).success()).isTrue();
        assertThat(provider.refund(rejected).success()).isFalse();
    }
}
