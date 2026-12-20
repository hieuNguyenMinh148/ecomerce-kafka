package com.company.ecommerce.common.events.payload;

import java.util.UUID;

/** Carries the one-time reset token for the notification service; restrict read access to this topic. */
public record PasswordResetRequested(UUID userId, String email, String fullName, String resetToken) {
}
