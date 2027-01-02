package com.company.ecommerce.notification.dto.response;

import com.company.ecommerce.notification.entity.NotificationStatus;
import com.company.ecommerce.notification.entity.NotificationType;

import java.time.Instant;
import java.util.UUID;

/** A customer's own notification history: what was sent and when, never the e-mail body. */
public record NotificationResponse(
        UUID id,
        NotificationType type,
        String subject,
        NotificationStatus status,
        UUID orderId,
        Instant createdAt,
        Instant sentAt) {
}
