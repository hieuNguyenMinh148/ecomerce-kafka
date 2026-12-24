package com.company.ecommerce.order.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.order.entity.ShippingAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;

/**
 * Asks shipping-service for the fee of the destination province (public quote endpoint). If shipping-service cannot
 * answer the order is refused with 503: guessing a fee would charge the customer a wrong total.
 */
@Component
@ConditionalOnProperty(prefix = "app.order", name = "shipping-fee-mode", havingValue = "remote", matchIfMissing = true)
public class RestShippingFeeCalculator implements ShippingFeeCalculator {

    private static final Logger log = LoggerFactory.getLogger(RestShippingFeeCalculator.class);

    /** The part of the quote response order-service needs (consumer-side contract). */
    record Quote(BigDecimal fee, int estimatedDays, boolean freeShipping) {
    }

    private final RestClient client;

    public RestShippingFeeCalculator(RestClient.Builder builder,
                                     @Value("${app.clients.shipping-service.url:http://localhost:8087}")
                                     String baseUrl) {
        this.client = builder.baseUrl(baseUrl).build();
    }

    @Override
    public BigDecimal calculate(ShippingAddress address, BigDecimal subtotal, String currency) {
        try {
            Quote quote = client.get()
                    .uri("/api/shipping/quote?province={province}&subtotal={subtotal}",
                            address.getProvince(), subtotal.toPlainString())
                    .retrieve()
                    .body(Quote.class);
            if (quote == null || quote.fee() == null) {
                throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Shipping service returned no quote");
            }
            return quote.fee();
        } catch (RestClientException e) {
            log.warn("shipping-service quote failed: {}", e.toString());
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Shipping service is unavailable", e);
        }
    }
}
