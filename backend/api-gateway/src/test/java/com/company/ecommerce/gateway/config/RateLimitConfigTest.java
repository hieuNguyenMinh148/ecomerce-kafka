package com.company.ecommerce.gateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.net.InetSocketAddress;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitConfigTest {

    private final RateLimitConfig config = new RateLimitConfig();

    private MockServerWebExchange exchangeFrom(String address) {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/api/x")
                .remoteAddress(new InetSocketAddress(address, 40000)));
    }

    @Test
    void anonymousRequestsAreCountedPerClientAddress() {
        assertThat(config.ipKeyResolver().resolve(exchangeFrom("203.0.113.9")).block()).isEqualTo("none:ip:203.0.113.9");
        assertThat(config.userOrIpKeyResolver().resolve(exchangeFrom("203.0.113.9")).block())
                .isEqualTo("none:ip:203.0.113.9");
    }

    @Test
    void signedInRequestsAreCountedPerUserNotPerAddress() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject("user-42").build();
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(jwt, List.of(), "user-42");

        String key = config.userOrIpKeyResolver().resolve(exchangeFrom("203.0.113.9"))
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication))
                .block();

        assertThat(key).isEqualTo("none:user:user-42");
    }
}
