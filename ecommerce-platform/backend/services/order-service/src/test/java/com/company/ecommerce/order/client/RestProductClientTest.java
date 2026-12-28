package com.company.ecommerce.order.client;

import com.company.ecommerce.common.exception.BusinessException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class RestProductClientTest {

    private final CircuitBreakerRegistry breakers = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
            .slidingWindowSize(4)
            .minimumNumberOfCalls(4)
            .recordExceptions(HttpServerErrorException.class)
            .ignoreExceptions(HttpClientErrorException.class)
            .build());
    private final RetryRegistry retries = RetryRegistry.of(RetryConfig.custom()
            .maxAttempts(2)
            .waitDuration(Duration.ofMillis(1))
            .retryExceptions(HttpServerErrorException.class)
            .build());

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final RestProductClient client =
            new RestProductClient(builder, "http://products", breakers, retries, BulkheadRegistry.ofDefaults());

    private void fetch() {
        client.fetchActive(Set.of(UUID.randomUUID()));
    }

    @Test
    void retriesServerErrorOnce() {
        server.expect(ExpectedCount.twice(), anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(this::fetch).isInstanceOf(BusinessException.class);
        server.verify();
    }

    @Test
    void doesNotRetryClientError() {
        server.expect(ExpectedCount.once(), anything()).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(this::fetch).isInstanceOf(BusinessException.class);
        server.verify();
    }

    @Test
    void openCircuitStopsCallingProductService() {
        server.expect(ExpectedCount.times(4), anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(this::fetch).isInstanceOf(BusinessException.class);
        assertThatThrownBy(this::fetch).isInstanceOf(BusinessException.class);
        assertThat(breakers.circuitBreaker("product-service").getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThatThrownBy(this::fetch).isInstanceOf(BusinessException.class);
        server.verify();
    }
}
