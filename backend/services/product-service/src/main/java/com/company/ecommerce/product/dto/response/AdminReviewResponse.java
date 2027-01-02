package com.company.ecommerce.product.dto.response;

import java.time.Instant;
import java.util.UUID;

public record AdminReviewResponse(UUID id, UUID productId, UUID userId, int rating, String comment,
                                  boolean hidden, Instant createdAt) {
}
