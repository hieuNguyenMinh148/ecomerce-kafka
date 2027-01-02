package com.company.ecommerce.order.controller;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.order.dto.response.OrderStatsResponse;
import com.company.ecommerce.order.repository.OrderStatsRepository;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

@RestController
@RequestMapping("/api/admin/orders/stats")
@PreAuthorize(Authz.ORDER_READ_ANY)
public class OrderStatsController {

    private static final Duration DEFAULT_RANGE = Duration.ofDays(30);
    private static final Duration MAX_RANGE = Duration.ofDays(366);

    private final OrderStatsRepository stats;

    public OrderStatsController(OrderStatsRepository stats) {
        this.stats = stats;
    }

    @GetMapping
    public OrderStatsResponse stats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "Asia/Ho_Chi_Minh") String zone) {
        Instant end = to != null ? to : Instant.now();
        Instant start = from != null ? from : end.minus(DEFAULT_RANGE);
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(MAX_RANGE) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "from must be before to, at most 366 days apart");
        }
        // Region ids only: PostgreSQL reads an offset such as +07:00 with the opposite sign.
        if (!ZoneId.getAvailableZoneIds().contains(zone)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Unknown time zone");
        }
        return stats.stats(start, end, zone);
    }
}
