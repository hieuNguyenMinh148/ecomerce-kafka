package com.company.ecommerce.shipping.dto.response;

import com.company.ecommerce.shipping.entity.ShipmentStatus;

import java.time.LocalDate;
import java.util.List;

/** What anyone holding a tracking number may see: status and timeline only, never names, phones or addresses. */
public record PublicTrackingResponse(
        String trackingNumber,
        ShipmentStatus status,
        LocalDate estimatedDelivery,
        List<ShipmentEventResponse> events) {
}
