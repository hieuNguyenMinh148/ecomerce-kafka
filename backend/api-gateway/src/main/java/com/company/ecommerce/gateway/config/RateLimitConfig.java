package com.company.ecommerce.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/**
 * Who a request is counted against by the Redis token-bucket limiter (see the routes in application.yml).
 *
 * <p>The Redis bucket is identified by this key only, so the route id is part of it: otherwise browsing the catalog
 * would use up the (much smaller) login budget of the same client.</p>
 *
 * <p>Behind the ALB the real client address arrives in X-Forwarded-For; it is only trusted when
 * {@code server.forward-headers-strategy=framework} is set, otherwise a client could pick its own bucket.</p>
 */
@Configuration
public class RateLimitConfig {

    /** One bucket per route and client address: for anonymous endpoints such as login. */
    @Bean
    @Primary // the gateway's limiter filter factory needs one default; every route still names its resolver
    public KeyResolver ipKeyResolver() {
        return exchange -> Mono.just(routeId(exchange) + ":ip:" + clientAddress(exchange));
    }

    /** One bucket per route and signed-in user, falling back to the client address for anonymous calls. */
    @Bean
    public KeyResolver userOrIpKeyResolver() {
        return exchange -> ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .map(Authentication::getName)
                .map(name -> routeId(exchange) + ":user:" + name)
                .switchIfEmpty(Mono.fromSupplier(() -> routeId(exchange) + ":ip:" + clientAddress(exchange)));
    }

    static String routeId(ServerWebExchange exchange) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        return route == null ? "none" : route.getId();
    }

    static String clientAddress(ServerWebExchange exchange) {
        InetSocketAddress address = exchange.getRequest().getRemoteAddress();
        return address == null || address.getAddress() == null ? "unknown" : address.getAddress().getHostAddress();
    }
}
