package com.company.ecommerce.payment.provider;

import java.math.BigDecimal;
import java.util.UUID;

public record RefundRequest(UUID paymentId,
                            String chargeReference,
                            BigDecimal amount,
                            String currency,
                            String idempotencyKey,
                            String reason) {
}
