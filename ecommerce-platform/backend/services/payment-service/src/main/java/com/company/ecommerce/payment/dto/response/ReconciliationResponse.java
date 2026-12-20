package com.company.ecommerce.payment.dto.response;

import com.company.ecommerce.payment.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Totals per status for a period, to compare with the provider's settlement report. */
public record ReconciliationResponse(Instant from, Instant to, List<StatusTotal> totals) {

    public record StatusTotal(PaymentStatus status, long count, BigDecimal amount) {
    }
}
