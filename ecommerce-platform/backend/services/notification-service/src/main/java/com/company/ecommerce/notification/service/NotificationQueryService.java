package com.company.ecommerce.notification.service;

import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.notification.dto.response.AdminNotificationResponse;
import com.company.ecommerce.notification.dto.response.NotificationResponse;
import com.company.ecommerce.notification.entity.Notification;
import com.company.ecommerce.notification.entity.NotificationStatus;
import com.company.ecommerce.notification.repository.NotificationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class NotificationQueryService {

    private static final Set<String> SORTABLE = Set.of("createdAt");

    private final NotificationRepository notifications;

    public NotificationQueryService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    /** History of one customer, newest first. Skipped notifications (no address) are internal and hidden. */
    public PageResponse<NotificationResponse> forUser(UUID userId, int page, int size) {
        Pageable pageable = PageRequests.of(page, size, null, SORTABLE, "createdAt");
        return PageResponse.of(notifications.findByUserIdAndStatusNot(userId, NotificationStatus.SKIPPED, pageable)
                .map(n -> new NotificationResponse(n.getId(), n.getType(), n.getSubject(), n.getStatus(),
                        n.getOrderId(), n.getCreatedAt(), n.getSentAt())));
    }

    public PageResponse<AdminNotificationResponse> list(NotificationStatus status, int page, int size) {
        Pageable pageable = PageRequests.of(page, size, null, SORTABLE, "createdAt");
        Page<Notification> result = status == null ? notifications.findAll(pageable)
                : notifications.findByStatus(status, pageable);
        return PageResponse.of(result.map(n -> new AdminNotificationResponse(n.getId(), n.getUserId(),
                n.getOrderId(), n.getType(), n.getRecipient(), n.getSubject(), n.getStatus(), n.isRetryable(),
                n.getAttempts(), n.getLastError(), n.getCreatedAt(), n.getSentAt(), n.getUpdatedAt())));
    }
}
