package com.company.ecommerce.orchestrator.dto.response;

import java.time.Instant;

public record SagaStepResponse(String step, String direction, String status, String detail, Instant createdAt) {
}
