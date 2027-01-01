package com.company.ecommerce.order.mapper;

import com.company.ecommerce.order.dto.request.ShippingAddressRequest;
import com.company.ecommerce.order.dto.response.OrderItemResponse;
import com.company.ecommerce.order.dto.response.OrderResponse;
import com.company.ecommerce.order.dto.response.ShippingAddressResponse;
import com.company.ecommerce.order.dto.response.StatusHistoryResponse;
import com.company.ecommerce.order.entity.Order;
import com.company.ecommerce.order.entity.OrderItem;
import com.company.ecommerce.order.entity.OrderStatusHistory;
import com.company.ecommerce.order.entity.ShippingAddress;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface OrderMapper {

    OrderResponse toResponse(Order order);

    OrderItemResponse toResponse(OrderItem item);

    ShippingAddressResponse toResponse(ShippingAddress address);

    StatusHistoryResponse toResponse(OrderStatusHistory history);

    ShippingAddress toEntity(ShippingAddressRequest request);
}
