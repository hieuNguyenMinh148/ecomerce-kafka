package com.company.ecommerce.orchestrator.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.orchestrator.dto.response.SagaDetailResponse;
import com.company.ecommerce.orchestrator.dto.response.SagaResponse;
import com.company.ecommerce.orchestrator.entity.SagaState;
import com.company.ecommerce.orchestrator.service.SagaQueryService;
import com.company.ecommerce.orchestrator.service.SagaService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Saga monitoring (read) and the decisions staff can take on a saga waiting for review (write). */
@RestController
@RequestMapping("/api/admin/sagas")
@PreAuthorize(Authz.ORDER_READ_ANY)
public class SagaAdminController {

    private final SagaQueryService queries;
    private final SagaService sagaService;

    public SagaAdminController(SagaQueryService queries, SagaService sagaService) {
        this.queries = queries;
        this.sagaService = sagaService;
    }

    @GetMapping
    public PageResponse<SagaResponse> list(@RequestParam(required = false) SagaState state,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size,
                                           @RequestParam(required = false) String sort) {
        return queries.list(state, page, size, sort);
    }

    @GetMapping("/orders/{orderId}")
    public SagaDetailResponse byOrder(@PathVariable UUID orderId) {
        return queries.getByOrder(orderId);
    }

    /** Only for a saga stopped because the shipment could not be created. */
    @PostMapping("/orders/{orderId}/retry-shipment")
    @PreAuthorize(Authz.ORDER_UPDATE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SagaDetailResponse retryShipment(@PathVariable UUID orderId) {
        sagaService.retryShipment(orderId);
        return queries.getByOrder(orderId);
    }

    /** Only for a saga stopped because the shipment could not be created: refund, restock and cancel the order. */
    @PostMapping("/orders/{orderId}/cancel")
    @PreAuthorize(Authz.ORDER_UPDATE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SagaDetailResponse cancel(@PathVariable UUID orderId) {
        sagaService.cancelAfterReview(orderId);
        return queries.getByOrder(orderId);
    }
}
