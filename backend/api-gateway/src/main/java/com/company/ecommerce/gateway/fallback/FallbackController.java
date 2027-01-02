package com.company.ecommerce.gateway.fallback;

import com.company.ecommerce.common.events.EventHeaders;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Target of forward:/__fallback. Answers with the same error shape as the services. Security filters do not permit
 * this path from outside; only the gateway forwards to it.
 *
 * <p>The forward replaces the request path, so the path the client called is remembered on the way in.</p>
 */
@RestController
public class FallbackController implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(FallbackController.class);
    private static final String ORIGINAL_PATH = FallbackController.class.getName() + ".originalPath";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        exchange.getAttributes().put(ORIGINAL_PATH, exchange.getRequest().getPath().value());
        return chain.filter(exchange);
    }

    @RequestMapping("/__fallback")
    public ResponseEntity<Map<String, Object>> fallback(ServerWebExchange exchange) {
        String path = exchange.getAttributeOrDefault(ORIGINAL_PATH, exchange.getRequest().getPath().value());
        Throwable cause = exchange.getAttribute(ServerWebExchangeUtils.CIRCUITBREAKER_EXECUTION_EXCEPTION_ATTR);
        log.warn("fallback for {}: {}", path, cause == null ? "unknown cause" : cause.toString());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now());
        body.put("status", HttpStatus.SERVICE_UNAVAILABLE.value());
        body.put("code", "SERVICE_UNAVAILABLE");
        body.put("message", "The service is temporarily unavailable, please try again");
        body.put("path", path);
        String correlationId = exchange.getRequest().getHeaders().getFirst(EventHeaders.CORRELATION_ID);
        if (correlationId != null) {
            body.put("correlationId", correlationId);
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "10")
                .body(body);
    }
}