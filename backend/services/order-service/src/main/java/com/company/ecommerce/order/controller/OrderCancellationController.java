package com.company.ecommerce.order.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.order.dto.request.CancelOrderRequest;
import com.company.ecommerce.order.dto.response.CancellationResponse;
import com.company.ecommerce.order.service.OrderCancellationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
public class OrderCancellationController {

    private static final String ACCEPTED_MESSAGE = "Cancellation requested; the order will be updated shortly";

    private final OrderCancellationService cancellations;

    public OrderCancellationController(OrderCancellationService cancellations) {
        this.cancellations = cancellations;
    }

    /** The customer cancels their own confirmed order. Answers 202: the undo runs asynchronously. */
    @PostMapping("/orders/{id}/cancel")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CancellationResponse cancel(@PathVariable UUID id,
                                       @Valid @RequestBody(required = false) CancelOrderRequest request) {
        cancellations.request(id, SecurityUtils.requireUserId(), false, request == null ? null : request.reason());
        return new CancellationResponse(id, ACCEPTED_MESSAGE);
    }

    /** Staff cancel any confirmed order. */
    @PostMapping("/admin/orders/{id}/cancel")
    @PreAuthorize(Authz.ORDER_CANCEL_ANY)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CancellationResponse cancelAsStaff(@PathVariable UUID id,
                                              @Valid @RequestBody(required = false) CancelOrderRequest request) {
        cancellations.request(id, SecurityUtils.requireUserId(), true, request == null ? null : request.reason());
        return new CancellationResponse(id, ACCEPTED_MESSAGE);
    }
}
