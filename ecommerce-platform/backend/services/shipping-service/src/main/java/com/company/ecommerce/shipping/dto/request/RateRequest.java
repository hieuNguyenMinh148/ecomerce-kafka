package com.company.ecommerce.shipping.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record RateRequest(
        @NotBlank @Size(max = 100) String province,
        @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal baseFee,
        @Min(1) @Max(60) int estimatedDays) {
}
