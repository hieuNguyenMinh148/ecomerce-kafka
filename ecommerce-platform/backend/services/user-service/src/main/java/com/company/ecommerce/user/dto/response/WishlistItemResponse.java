package com.company.ecommerce.user.dto.response;

import java.time.Instant;
import java.util.UUID;

public record WishlistItemResponse(UUID productId, Instant addedAt) {
}
