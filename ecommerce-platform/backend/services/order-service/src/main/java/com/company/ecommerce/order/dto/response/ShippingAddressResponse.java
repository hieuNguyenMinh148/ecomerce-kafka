package com.company.ecommerce.order.dto.response;

public record ShippingAddressResponse(
        String recipientName,
        String phone,
        String addressLine,
        String ward,
        String district,
        String province) {
}
