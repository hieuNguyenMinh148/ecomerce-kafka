package com.company.ecommerce.order.service;

import com.company.ecommerce.order.entity.ShippingAddress;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class FlatRateShippingFeeCalculator implements ShippingFeeCalculator {

    private final BigDecimal fee;

    public FlatRateShippingFeeCalculator(@Value("${app.order.flat-shipping-fee:0}") BigDecimal fee) {
        this.fee = fee;
    }

    @Override
    public BigDecimal calculate(ShippingAddress address, BigDecimal subtotal, String currency) {
        return fee;
    }
}
