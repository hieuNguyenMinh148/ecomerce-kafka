package com.company.ecommerce.inventory.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record ThresholdRequest(@Min(0) @Max(1_000_000) int threshold) {
}
