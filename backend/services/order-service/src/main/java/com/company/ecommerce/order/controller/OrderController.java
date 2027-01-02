package com.company.ecommerce.order.controller;

import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.order.dto.request.CreateOrderRequest;
import com.company.ecommerce.order.dto.response.OrderDetailResponse;
import com.company.ecommerce.order.dto.response.OrderResponse;
import com.company.ecommerce.order.entity.OrderStatus;
import com.company.ecommerce.order.service.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /**
     * Accepts the order for asynchronous processing (the saga confirms or cancels it later), hence 202.
     * The Idempotency-Key header makes retries safe: same key, same order.
     */
    @PostMapping
    public ResponseEntity<OrderResponse> create(
            @RequestHeader("Idempotency-Key")
            @Pattern(regexp = "^[A-Za-z0-9_-]{8,100}$", message = "8-100 characters: letters, digits, - _")
            String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        return ResponseEntity.accepted()
                .body(orderService.create(SecurityUtils.requireUserId(), idempotencyKey, request));
    }

    @GetMapping
    public PageResponse<OrderResponse> myOrders(@RequestParam(required = false) OrderStatus status,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size,
                                                @RequestParam(required = false) String sort) {
        return orderService.listForUser(SecurityUtils.requireUserId(), status, page, size, sort);
    }

    /** Another user's order id answers 404, never 403, so ids cannot be probed. */
    @GetMapping("/{id}")
    public OrderDetailResponse get(@PathVariable UUID id) {
        return orderService.getForUser(SecurityUtils.requireUserId(), id);
    }
}
