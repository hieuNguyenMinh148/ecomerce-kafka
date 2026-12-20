package com.company.ecommerce.payment.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Body of the (mock) provider callback. {@code status} is SUCCEEDED or FAILED. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WebhookPayload(String providerReference, String status, String reason) {
}
