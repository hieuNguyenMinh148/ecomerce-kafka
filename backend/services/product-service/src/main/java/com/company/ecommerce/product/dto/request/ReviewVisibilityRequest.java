package com.company.ecommerce.product.dto.request;

import jakarta.validation.constraints.NotNull;

public record ReviewVisibilityRequest(@NotNull Boolean hidden) {
}
