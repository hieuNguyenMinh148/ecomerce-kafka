package com.company.ecommerce.notification.dto.response;

import com.company.ecommerce.notification.entity.NotificationStatus;
import com.company.ecommerce.notification.entity.NotificationType;

import java.time.Instant;
import java.util.UUID;

public record AdminNotificationResponse(
        UUID id,
        UUID userId,
        UUID orderId,
        NotificationType type,
        String recipient,
        String subject,
        NotificationStatus status,
        boolean retryable,
        int attempts,
        String lastError,
        Instant createdAt,
        Instant sentAt,
        Instant updatedAt) {
}
