package com.company.ecommerce.user.dto.request;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record WishlistAddRequest(@NotNull UUID productId) {
}
