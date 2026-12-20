package com.company.ecommerce.cart.client;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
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
import java.util.stream.Collectors;

/** Synchronous call to product-service. Timeouts come from spring.http.client.*; correlation id is forwarded. */
@Component
public class RestProductClient implements ProductClient {

    private static final Logger log = LoggerFactory.getLogger(RestProductClient.class);

    private final RestClient client;

    public RestProductClient(RestClient.Builder builder,
                             @Value("${app.clients.product-service.url:http://localhost:8082}") String baseUrl) {
        this.client = builder.baseUrl(baseUrl).build();
    }

    @Override
    public Map<UUID, ProductInfo> fetchActive(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String csv = ids.stream().map(UUID::toString).collect(Collectors.joining(","));
        try {
            List<ProductInfo> products = client.get()
                    .uri(uri -> uri.path("/api/products/batch").queryParam("ids", csv).build())
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<ProductInfo>>() {
                    });
            return products == null ? Map.of()
                    : products.stream().collect(Collectors.toMap(ProductInfo::id, Function.identity()));
        } catch (RestClientException e) {
            log.warn("product-service call failed: {}", e.toString());
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Product service is unavailable", e);
        }
    }
}
