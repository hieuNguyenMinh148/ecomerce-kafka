package com.company.ecommerce.product.dto.request;

import com.company.ecommerce.product.entity.ProductStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ProductRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "only letters, digits, . _ -")
        String sku,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 10000) String description,
        @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal price,
        @Pattern(regexp = "^[A-Z]{3}$", message = "ISO 4217 code, e.g. VND") String currency,
        UUID categoryId,
        ProductStatus status,
        @Size(max = 10) List<@NotBlank @Size(max = 500) String> images) {
}
