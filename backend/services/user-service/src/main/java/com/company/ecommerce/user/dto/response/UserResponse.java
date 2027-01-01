package com.company.ecommerce.user.dto.response;

import com.company.ecommerce.user.entity.UserStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String email,
        String fullName,
        String phone,
        UserStatus status,
        List<String> roles,
        Instant createdAt) {
}
