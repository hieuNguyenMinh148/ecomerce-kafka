package com.company.ecommerce.payment.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.payment.dto.request.RefundRequestBody;
import com.company.ecommerce.payment.dto.response.PaymentDetailResponse;
import com.company.ecommerce.payment.dto.response.PaymentResponse;
import com.company.ecommerce.payment.dto.response.ReconciliationResponse;
import com.company.ecommerce.payment.entity.PaymentStatus;
import com.company.ecommerce.payment.service.PaymentQueryService;
import com.company.ecommerce.payment.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/payments")
public class PaymentAdminController {

    private final PaymentQueryService queries;
    private final PaymentService paymentService;

    public PaymentAdminController(PaymentQueryService queries, PaymentService paymentService) {
        this.queries = queries;
        this.paymentService = paymentService;
    }

    @GetMapping
    @PreAuthorize(Authz.PAYMENT_READ)
    public PageResponse<PaymentResponse> list(
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) UUID orderId,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return queries.list(status, orderId, userId, from, to, page, size, sort);
    }

    @GetMapping("/reconciliation")
    @PreAuthorize(Authz.PAYMENT_READ)
    public ReconciliationResponse reconciliation(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return queries.reconciliation(from, to);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Authz.PAYMENT_READ)
    public PaymentDetailResponse get(@PathVariable UUID id) {
        return queries.get(id);
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize(Authz.PAYMENT_READ)
    public PaymentDetailResponse byOrder(@PathVariable UUID orderId) {
        return queries.getByOrder(orderId);
    }

    /** Starts a refund and returns immediately; the outcome is visible on the payment and in payment.events. */
    @PostMapping("/{id}/refund")
    @PreAuthorize(Authz.PAYMENT_REFUND)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PaymentDetailResponse refund(@PathVariable UUID id, @Valid @RequestBody RefundRequestBody request) {
        paymentService.adminRefund(id, request.reason());
        return queries.get(id);
    }
}
