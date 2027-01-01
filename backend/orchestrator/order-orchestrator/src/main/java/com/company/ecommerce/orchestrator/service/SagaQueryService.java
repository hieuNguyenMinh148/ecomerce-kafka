package com.company.ecommerce.orchestrator.service;

import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.orchestrator.dto.response.SagaDetailResponse;
import com.company.ecommerce.orchestrator.dto.response.SagaResponse;
import com.company.ecommerce.orchestrator.dto.response.SagaStepResponse;
import com.company.ecommerce.orchestrator.entity.Saga;
import com.company.ecommerce.orchestrator.entity.SagaState;
import com.company.ecommerce.orchestrator.repository.SagaRepository;
import com.company.ecommerce.orchestrator.repository.SagaStepHistoryRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Read side for the admin portal (saga monitoring). */
@Service
@Transactional(readOnly = true)
public class SagaQueryService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt", "state");

    private final SagaRepository sagas;
    private final SagaStepHistoryRepository history;

    public SagaQueryService(SagaRepository sagas, SagaStepHistoryRepository history) {
        this.sagas = sagas;
        this.history = history;
    }

    public PageResponse<SagaResponse> list(SagaState state, int page, int size, String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt");
        Page<Saga> result = state == null ? sagas.findAll(pageable) : sagas.findByState(state, pageable);
        return PageResponse.of(result.map(SagaQueryService::toResponse));
    }

    public SagaDetailResponse getByOrder(UUID orderId) {
        Saga saga = sagas.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Saga for order", orderId));
        List<SagaStepResponse> steps = history.findBySagaIdOrderByCreatedAtAscIdAsc(saga.getId()).stream()
                .map(h -> new SagaStepResponse(h.getStep(), h.getDirection(), h.getStatus(), h.getDetail(),
                        h.getCreatedAt()))
                .toList();
        return new SagaDetailResponse(toResponse(saga), steps);
    }

    private static SagaResponse toResponse(Saga saga) {
        return new SagaResponse(saga.getId(), saga.getOrderId(), saga.getUserId(), saga.getState(),
                saga.getAmount(), saga.getCurrency(), saga.getRetryCount(), saga.getDeadlineAt(),
                saga.getNextRetryAt(), saga.getFailureReason(), saga.getCreatedAt(), saga.getUpdatedAt(),
                saga.getCompletedAt());
    }
}
