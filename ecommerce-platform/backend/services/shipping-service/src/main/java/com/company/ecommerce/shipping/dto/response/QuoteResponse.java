package com.company.ecommerce.shipping.dto.response;

import java.math.BigDecimal;

public record QuoteResponse(BigDecimal fee, String currency, int estimatedDays, boolean freeShipping) {
}
