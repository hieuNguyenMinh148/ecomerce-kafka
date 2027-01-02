package com.company.ecommerce.product.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Public view: deliberately without the reviewer's user id. */
public record ReviewResponse(UUID id, int rating, String comment, Instant createdAt, Instant updatedAt) {
}
