package com.company.ecommerce.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Rejects an access token whose id (jti) was put on the denylist by logout. The signature of such a token is still
 * valid until it expires, so without this check a stolen token would keep working for its whole lifetime on every
 * service that does not look at the denylist. Fail-open: if Redis is down the request continues (tokens are short-lived).
 */
@Component
public class RevokedTokenWebFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(RevokedTokenWebFilter.class);

    /** Same key layout as RevokedTokenStore in user-service. */
    static final String PREFIX = "revoked:jti:";

    private final ReactiveStringRedisTemplate redis;

    public RevokedTokenWebFilter(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .map(JwtAuthenticationToken.class::cast)
                .mapNotNull(authentication -> authentication.getToken().getId())
                .flatMap(this::isRevoked)
                .defaultIfEmpty(false)
                .flatMap(revoked -> revoked ? reject(exchange) : chain.filter(exchange));
    }

    private Mono<Boolean> isRevoked(String jti) {
        return redis.hasKey(PREFIX + jti).onErrorResume(error -> {
            log.warn("Revoked-token lookup failed, letting the request through: {}", error.toString());
            return Mono.just(false);
        });
    }

    private Mono<Void> reject(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE,
                "Bearer error=\"invalid_token\", error_description=\"The token has been revoked\"");
        return exchange.getResponse().setComplete();
    }
}
