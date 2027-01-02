package com.company.ecommerce.notification.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationRetryJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationRetryJob.class);

    private final NotificationService notificationService;

    public NotificationRetryJob(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Scheduled(fixedDelayString = "${app.notification.retry-interval-ms:30000}")
    public void run() {
        try {
            notificationService.retryDue();
        } catch (Exception e) {
            log.warn("Notification retry scan failed, will retry: {}", e.toString());
        }
    }
}
