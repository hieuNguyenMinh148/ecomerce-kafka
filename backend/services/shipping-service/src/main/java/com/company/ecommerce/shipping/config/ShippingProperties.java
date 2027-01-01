package com.company.ecommerce.shipping.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@ConfigurationProperties(prefix = "app.shipping")
@Getter
@Setter
public class ShippingProperties {

    private String carrier = "mock";

    /** Subtotal at or above which shipping is free; zero disables free shipping. */
    private BigDecimal freeShippingThreshold = BigDecimal.ZERO;
}
