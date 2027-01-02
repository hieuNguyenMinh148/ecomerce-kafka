package com.company.ecommerce.user.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$",
                message = "must be 8-72 characters and contain a letter and a digit")
        String password,
        @NotBlank @Size(max = 150) String fullName,
        @Pattern(regexp = "^[0-9+() -]{8,20}$", message = "invalid phone number") String phone) {
}
