package com.company.ecommerce.product.dto.request;

import com.company.ecommerce.product.entity.ProductStatus;
import jakarta.validation.constraints.NotNull;

public record StatusRequest(@NotNull ProductStatus status) {
}
