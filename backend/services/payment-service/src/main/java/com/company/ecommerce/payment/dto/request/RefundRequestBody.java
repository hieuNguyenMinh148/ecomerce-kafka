package com.company.ecommerce.payment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefundRequestBody(@NotBlank @Size(max = 255) String reason) {
}
