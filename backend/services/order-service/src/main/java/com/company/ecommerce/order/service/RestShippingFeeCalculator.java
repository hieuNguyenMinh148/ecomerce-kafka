package com.company.ecommerce.order.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.order.entity.ShippingAddress;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.function.Supplier;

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

    static final String INSTANCE = "shipping-service";

    private final RestClient client;
    private final CircuitBreaker circuitBreaker;
    private final Retry retry;
    private final Bulkhead bulkhead;

    public RestShippingFeeCalculator(RestClient.Builder builder,
                                     @Value("${app.clients.shipping-service.url:http://localhost:8087}")
                                     String baseUrl,
                                     CircuitBreakerRegistry circuitBreakers,
                                     RetryRegistry retries,
                                     BulkheadRegistry bulkheads) {
        this.client = builder.baseUrl(baseUrl).build();
        this.circuitBreaker = circuitBreakers.circuitBreaker(INSTANCE);
        this.retry = retries.retry(INSTANCE);
        this.bulkhead = bulkheads.bulkhead(INSTANCE);
    }

    @Override
    public BigDecimal calculate(ShippingAddress address, BigDecimal subtotal, String currency) {
        Supplier<Quote> call = CircuitBreaker.decorateSupplier(circuitBreaker, () -> request(address, subtotal));
        call = Bulkhead.decorateSupplier(bulkhead, Retry.decorateSupplier(retry, call));
        try {
            Quote quote = call.get();
            if (quote == null || quote.fee() == null) {
                throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Shipping service returned no quote");
            }
            return quote.fee();
        } catch (CallNotPermittedException | BulkheadFullException | RestClientException e) {
            log.warn("shipping-service quote failed: {}", e.toString());
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Shipping service is unavailable", e);
        }
    }

    private Quote request(ShippingAddress address, BigDecimal subtotal) {
        return client.get()
                .uri("/api/shipping/quote?province={province}&subtotal={subtotal}",
                        address.getProvince(), subtotal.toPlainString())
                .retrieve()
                .body(Quote.class);
    }
}
