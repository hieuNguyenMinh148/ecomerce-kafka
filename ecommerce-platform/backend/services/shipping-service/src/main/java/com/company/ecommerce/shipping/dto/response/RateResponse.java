package com.company.ecommerce.shipping.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record RateResponse(String province, BigDecimal baseFee, int estimatedDays, Instant updatedAt) {
}
