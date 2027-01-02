package com.company.ecommerce.order.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.order.entity.ShippingAddress;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RestShippingFeeCalculatorTest {

    private final RetryRegistry retries = RetryRegistry.of(RetryConfig.custom()
            .maxAttempts(2)
            .waitDuration(Duration.ofMillis(1))
            .retryExceptions(HttpServerErrorException.class)
            .build());
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final RestShippingFeeCalculator calculator = new RestShippingFeeCalculator(builder, "http://shipping",
            CircuitBreakerRegistry.ofDefaults(), retries, BulkheadRegistry.ofDefaults());

    private BigDecimal calculate() {
        ShippingAddress address = new ShippingAddress();
        address.setProvince("HCM");
        return calculator.calculate(address, BigDecimal.TEN, "VND");
    }

    @Test
    void recoversWhenSecondAttemptSucceeds() {
        server.expect(ExpectedCount.once(), anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        server.expect(ExpectedCount.once(), anything()).andRespond(withSuccess(
                "{\"fee\":30000,\"estimatedDays\":2,\"freeShipping\":false}", MediaType.APPLICATION_JSON));

        assertThat(calculate()).isEqualByComparingTo("30000");
        server.verify();
    }

    @Test
    void refusesOrderWhenAllAttemptsFail() {
        server.expect(ExpectedCount.twice(), anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(this::calculate).isInstanceOf(BusinessException.class);
        server.verify();
    }
}
