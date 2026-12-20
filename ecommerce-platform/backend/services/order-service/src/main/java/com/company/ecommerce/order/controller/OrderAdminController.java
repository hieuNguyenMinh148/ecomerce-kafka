package com.company.ecommerce.order.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.order.dto.response.OrderDetailResponse;
import com.company.ecommerce.order.dto.response.OrderResponse;
import com.company.ecommerce.order.entity.OrderStatus;
import com.company.ecommerce.order.service.OrderService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/** Status changes and cancellations by staff arrive in Phase 4, because they must go through the saga. */
@RestController
@RequestMapping("/api/admin/orders")
@PreAuthorize(Authz.ORDER_READ_ANY)
public class OrderAdminController {

    private final OrderService orderService;

    public OrderAdminController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public PageResponse<OrderResponse> list(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return orderService.listAll(userId, status, from, to, page, size, sort);
    }

    @GetMapping("/{id}")
    public OrderDetailResponse get(@PathVariable UUID id) {
        return orderService.getAny(id);
    }
}
