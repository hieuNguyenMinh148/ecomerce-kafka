package com.company.ecommerce.order.mapper;

import com.company.ecommerce.order.dto.request.ShippingAddressRequest;
import com.company.ecommerce.order.dto.response.OrderItemResponse;
import com.company.ecommerce.order.dto.response.OrderResponse;
import com.company.ecommerce.order.dto.response.ShippingAddressResponse;
import com.company.ecommerce.order.dto.response.StatusHistoryResponse;
import com.company.ecommerce.order.entity.Order;
import com.company.ecommerce.order.entity.OrderItem;
import com.company.ecommerce.order.entity.OrderStatus;
import com.company.ecommerce.order.entity.OrderStatusHistory;
import com.company.ecommerce.order.entity.ShippingAddress;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-29T04:17:12+0700",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Amazon.com Inc.)"
)
@Component
public class OrderMapperImpl implements OrderMapper {

    @Override
    public OrderResponse toResponse(Order order) {
        if ( order == null ) {
            return null;
        }

        UUID id = null;
        UUID userId = null;
        OrderStatus status = null;
        BigDecimal subtotal = null;
        BigDecimal shippingFee = null;
        BigDecimal total = null;
        String currency = null;
        List<OrderItemResponse> items = null;
        ShippingAddressResponse shippingAddress = null;
        String note = null;
        Instant createdAt = null;
        Instant updatedAt = null;

        id = order.getId();
        userId = order.getUserId();
        status = order.getStatus();
        subtotal = order.getSubtotal();
        shippingFee = order.getShippingFee();
        total = order.getTotal();
        currency = order.getCurrency();
        items = orderItemListToOrderItemResponseList( order.getItems() );
        shippingAddress = toResponse( order.getShippingAddress() );
        note = order.getNote();
        createdAt = order.getCreatedAt();
        updatedAt = order.getUpdatedAt();

        OrderResponse orderResponse = new OrderResponse( id, userId, status, subtotal, shippingFee, total, currency, items, shippingAddress, note, createdAt, updatedAt );

        return orderResponse;
    }

    @Override
    public OrderItemResponse toResponse(OrderItem item) {
        if ( item == null ) {
            return null;
        }

        UUID productId = null;
        String sku = null;
        String productName = null;
        BigDecimal unitPrice = null;
        int quantity = 0;
        BigDecimal lineTotal = null;

        productId = item.getProductId();
        sku = item.getSku();
        productName = item.getProductName();
        unitPrice = item.getUnitPrice();
        quantity = item.getQuantity();
        lineTotal = item.getLineTotal();

        OrderItemResponse orderItemResponse = new OrderItemResponse( productId, sku, productName, unitPrice, quantity, lineTotal );

        return orderItemResponse;
    }

    @Override
    public ShippingAddressResponse toResponse(ShippingAddress address) {
        if ( address == null ) {
            return null;
        }

        String recipientName = null;
        String phone = null;
        String addressLine = null;
        String ward = null;
        String district = null;
        String province = null;

        recipientName = address.getRecipientName();
        phone = address.getPhone();
        addressLine = address.getAddressLine();
        ward = address.getWard();
        district = address.getDistrict();
        province = address.getProvince();

        ShippingAddressResponse shippingAddressResponse = new ShippingAddressResponse( recipientName, phone, addressLine, ward, district, province );

        return shippingAddressResponse;
    }

    @Override
    public StatusHistoryResponse toResponse(OrderStatusHistory history) {
        if ( history == null ) {
            return null;
        }

        OrderStatus fromStatus = null;
        OrderStatus toStatus = null;
        String reason = null;
        Instant createdAt = null;

        fromStatus = history.getFromStatus();
        toStatus = history.getToStatus();
        reason = history.getReason();
        createdAt = history.getCreatedAt();

        StatusHistoryResponse statusHistoryResponse = new StatusHistoryResponse( fromStatus, toStatus, reason, createdAt );

        return statusHistoryResponse;
    }

    @Override
    public ShippingAddress toEntity(ShippingAddressRequest request) {
        if ( request == null ) {
            return null;
        }

        ShippingAddress shippingAddress = new ShippingAddress();

        shippingAddress.setRecipientName( request.recipientName() );
        shippingAddress.setPhone( request.phone() );
        shippingAddress.setAddressLine( request.addressLine() );
        shippingAddress.setWard( request.ward() );
        shippingAddress.setDistrict( request.district() );
        shippingAddress.setProvince( request.province() );

        return shippingAddress;
    }

    protected List<OrderItemResponse> orderItemListToOrderItemResponseList(List<OrderItem> list) {
        if ( list == null ) {
            return null;
        }

        List<OrderItemResponse> list1 = new ArrayList<OrderItemResponse>( list.size() );
        for ( OrderItem orderItem : list ) {
            list1.add( toResponse( orderItem ) );
        }

        return list1;
    }
}
