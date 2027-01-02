package com.company.ecommerce.orchestrator.dto.response;

import java.util.List;

public record SagaDetailResponse(SagaResponse saga, List<SagaStepResponse> history) {
}
