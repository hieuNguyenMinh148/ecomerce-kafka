package com.company.ecommerce.cart.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record CartResponse(List<CartItemResponse> items, int itemCount, BigDecimal subtotal, String currency) {
}
