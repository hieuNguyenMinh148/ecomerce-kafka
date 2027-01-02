package com.company.ecommerce.order.dto.response;

import java.util.UUID;

/** Cancelling is asynchronous: this only confirms the request was accepted. The order becomes CANCELLED later. */
public record CancellationResponse(UUID orderId, String message) {
}
