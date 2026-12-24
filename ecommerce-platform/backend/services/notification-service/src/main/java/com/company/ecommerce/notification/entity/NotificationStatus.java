package com.company.ecommerce.notification.entity;

/** PENDING: not delivered yet. SENT: delivered. FAILED: last attempt failed (may be retried). SKIPPED: no recipient. */
public enum NotificationStatus {
    PENDING,
    SENT,
    FAILED,
    SKIPPED
}
