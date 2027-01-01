package com.company.ecommerce.notification.controller;

import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.notification.dto.response.NotificationResponse;
import com.company.ecommerce.notification.service.NotificationQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationQueryService queries;

    public NotificationController(NotificationQueryService queries) {
        this.queries = queries;
    }

    /** "Notification history" of the account page. */
    @GetMapping
    public PageResponse<NotificationResponse> mine(@RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return queries.forUser(SecurityUtils.requireUserId(), page, size);
    }
}
