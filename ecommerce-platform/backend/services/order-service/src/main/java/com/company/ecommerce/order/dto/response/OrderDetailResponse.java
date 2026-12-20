package com.company.ecommerce.order.dto.response;

import java.util.List;

/** Order plus its status timeline: what the customer sees as "order tracking". */
public record OrderDetailResponse(OrderResponse order, List<StatusHistoryResponse> history) {
}
