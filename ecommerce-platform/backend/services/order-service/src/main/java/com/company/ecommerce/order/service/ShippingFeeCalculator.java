package com.company.ecommerce.order.service;

import com.company.ecommerce.order.entity.ShippingAddress;

import java.math.BigDecimal;

/** Port for shipping fee calculation. Phase 3 uses a flat rate; Phase 4 asks shipping-service. */
public interface ShippingFeeCalculator {

    BigDecimal calculate(ShippingAddress address, BigDecimal subtotal, String currency);
}
