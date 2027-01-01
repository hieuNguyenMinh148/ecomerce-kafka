package com.company.ecommerce.shipping.dto.response;

import java.util.List;

public record ShipmentDetailResponse(ShipmentResponse shipment, List<ShipmentEventResponse> events) {
}
