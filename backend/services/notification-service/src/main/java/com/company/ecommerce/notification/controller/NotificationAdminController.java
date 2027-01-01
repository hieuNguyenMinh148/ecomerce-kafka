package com.company.ecommerce.notification.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.notification.dto.response.AdminNotificationResponse;
import com.company.ecommerce.notification.entity.NotificationStatus;
import com.company.ecommerce.notification.service.NotificationQueryService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Delivery monitoring: for example {@code ?status=FAILED} lists e-mails that could not be sent. */
@RestController
@RequestMapping("/api/admin/notifications")
@PreAuthorize(Authz.CUSTOMER_READ)
public class NotificationAdminController {

    private final NotificationQueryService queries;

    public NotificationAdminController(NotificationQueryService queries) {
        this.queries = queries;
    }

    @GetMapping
    public PageResponse<AdminNotificationResponse> list(@RequestParam(required = false) NotificationStatus status,
                                                        @RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "20") int size) {
        return queries.list(status, page, size);
    }
}
