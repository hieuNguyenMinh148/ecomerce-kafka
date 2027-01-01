package com.company.ecommerce.user.dto.response;

import java.util.UUID;

public record AddressResponse(
        UUID id,
        String label,
        String recipientName,
        String phone,
        String addressLine,
        String ward,
        String district,
        String province,
        boolean defaultAddress) {
}
