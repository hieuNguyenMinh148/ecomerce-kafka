package com.company.ecommerce.common.events.payload;

import java.util.UUID;

public record UserRegistered(UUID userId, String email, String fullName) {
}
