package com.company.ecommerce.user.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AddressRequest(
        @Size(max = 50) String label,
        @NotBlank @Size(max = 150) String recipientName,
        @NotBlank @Pattern(regexp = "^[0-9+() -]{8,20}$", message = "invalid phone number") String phone,
        @NotBlank @Size(max = 255) String addressLine,
        @Size(max = 100) String ward,
        @Size(max = 100) String district,
        @NotBlank @Size(max = 100) String province,
        boolean defaultAddress) {
}
