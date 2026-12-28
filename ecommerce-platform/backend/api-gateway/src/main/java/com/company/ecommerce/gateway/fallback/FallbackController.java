package com.company.ecommerce.gateway.fallback;

import com.company.ecommerce.common.events.EventHeaders;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Target of forward:/__fallback. Answers with the same error shape as the services. Security filters do not permit
 * this path from outside; only the gateway forwards to it.
 */
@RestController
public class FallbackController {

    private static final Logger log = LoggerFactory.getLogger(FallbackController.class);

    @RequestMapping("/__fallback")
    public ResponseEntity<Map<String, Object>> fallback(ServerWebExchange exchange) {
        Set<URI> originals = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ORIGINAL_REQUEST_URL_ATTR);
        String path = originals == null || originals.isEmpty()
                ? exchange.getRequest().getPath().value()
                : originals.iterator().next().getPath();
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
