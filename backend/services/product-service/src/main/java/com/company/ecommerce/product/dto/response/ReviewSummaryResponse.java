package com.company.ecommerce.product.dto.response;

import java.util.Map;

/** {@code countByRating} always has the keys 1 to 5. */
public record ReviewSummaryResponse(long total, double average, Map<Integer, Long> countByRating) {
}
