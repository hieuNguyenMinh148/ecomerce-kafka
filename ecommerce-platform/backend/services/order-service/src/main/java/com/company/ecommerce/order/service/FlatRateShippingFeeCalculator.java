package com.company.ecommerce.order.service;

import com.company.ecommerce.order.entity.ShippingAddress;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Fixed fee, selected with {@code app.order.shipping-fee-mode=flat} (tests and offline development). */
@Component
@ConditionalOnProperty(prefix = "app.order", name = "shipping-fee-mode", havingValue = "flat")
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
