package com.company.ecommerce.cart.client;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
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
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Synchronous call to product-service. Timeouts come from spring.http.client.*; correlation id is forwarded. */
@Component
public class RestProductClient implements ProductClient {

    private static final Logger log = LoggerFactory.getLogger(RestProductClient.class);

    static final String INSTANCE = "product-service";

    private final RestClient client;
    private final CircuitBreaker circuitBreaker;
    private final Retry retry;
    private final Bulkhead bulkhead;

    public RestProductClient(RestClient.Builder builder,
                             @Value("${app.clients.product-service.url:http://localhost:8082}") String baseUrl,
                             CircuitBreakerRegistry circuitBreakers,
                             RetryRegistry retries,
                             BulkheadRegistry bulkheads) {
        this.client = builder.baseUrl(baseUrl).build();
        this.circuitBreaker = circuitBreakers.circuitBreaker(INSTANCE);
        this.retry = retries.retry(INSTANCE);
        this.bulkhead = bulkheads.bulkhead(INSTANCE);
    }

    @Override
    public Map<UUID, ProductInfo> fetchActive(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String csv = ids.stream().map(UUID::toString).collect(Collectors.joining(","));
        // Bulkhead -> retry -> circuit breaker: every attempt is counted by the breaker, an open breaker is not retried.
        Supplier<List<ProductInfo>> call = CircuitBreaker.decorateSupplier(circuitBreaker, () -> request(csv));
        call = Bulkhead.decorateSupplier(bulkhead, Retry.decorateSupplier(retry, call));
        try {
            List<ProductInfo> products = call.get();
            return products == null ? Map.of()
                    : products.stream().collect(Collectors.toMap(ProductInfo::id, Function.identity()));
        } catch (CallNotPermittedException | BulkheadFullException e) {
            log.warn("product-service call rejected: {}", e.getMessage());
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Product service is unavailable", e);
        } catch (RestClientException e) {
            log.warn("product-service call failed: {}", e.toString());
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Product service is unavailable", e);
        }
    }

    private List<ProductInfo> request(String csv) {
        return client.get()
                .uri(uri -> uri.path("/api/products/batch").queryParam("ids", csv).build())
                .retrieve()
                .body(new ParameterizedTypeReference<List<ProductInfo>>() {
                });
    }
}
