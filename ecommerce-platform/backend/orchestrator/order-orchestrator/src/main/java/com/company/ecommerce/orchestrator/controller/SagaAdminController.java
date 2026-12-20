package com.company.ecommerce.orchestrator.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.orchestrator.dto.response.SagaDetailResponse;
import com.company.ecommerce.orchestrator.dto.response.SagaResponse;
import com.company.ecommerce.orchestrator.entity.SagaState;
import com.company.ecommerce.orchestrator.service.SagaQueryService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Monitoring only. Resolving NEEDS_REVIEW sagas (retry, cancel) is added in Phase 4.3. */
@RestController
@RequestMapping("/api/admin/sagas")
@PreAuthorize(Authz.ORDER_READ_ANY)
public class SagaAdminController {

    private final SagaQueryService queries;

    public SagaAdminController(SagaQueryService queries) {
        this.queries = queries;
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
}
