package com.company.ecommerce.shipping.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ShippingConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
