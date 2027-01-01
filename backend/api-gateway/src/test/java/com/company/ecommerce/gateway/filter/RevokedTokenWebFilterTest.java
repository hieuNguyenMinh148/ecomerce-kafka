package com.company.ecommerce.gateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RevokedTokenWebFilterTest {

    private final ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
    private final RevokedTokenWebFilter filter = new RevokedTokenWebFilter(redis);

    private Jwt jwt(String jti) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "RS256").subject("user-1");
        if (jti != null) {
            builder.claim("jti", jti);
        }
        return builder.build();
    }

    private MockServerWebExchange exchange() {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders"));
    }

    /** Runs the filter as an authenticated request and reports whether the request reached the backend. */
    private boolean passes(MockServerWebExchange exchange, Jwt token) {
        AtomicBoolean reached = new AtomicBoolean();
        WebFilterChain chain = ex -> {
            reached.set(true);
            return Mono.empty();
        };
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(token, List.of());
        filter.filter(exchange, chain)
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication))
                .block();
        return reached.get();
    }

    @Test
    void revokedTokenIsRejectedWith401() {
        when(redis.hasKey("revoked:jti:abc")).thenReturn(Mono.just(true));
        MockServerWebExchange exchange = exchange();

        boolean reached = passes(exchange, jwt("abc"));

        assertThat(reached).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getHeaders().getFirst("WWW-Authenticate")).contains("revoked");
    }

    @Test
    void tokenThatWasNotRevokedPasses() {
        when(redis.hasKey("revoked:jti:abc")).thenReturn(Mono.just(false));

        assertThat(passes(exchange(), jwt("abc"))).isTrue();
    }

    @Test
    void redisFailureFailsOpen() {
        when(redis.hasKey("revoked:jti:abc")).thenReturn(Mono.error(new IllegalStateException("redis down")));

        assertThat(passes(exchange(), jwt("abc"))).isTrue();
    }

    @Test
    void tokenWithoutAnIdIsNotLookedUp() {
        assertThat(passes(exchange(), jwt(null))).isTrue();
        verifyNoInteractions(redis);
    }

    @Test
    void anonymousRequestsPassWithoutTouchingRedis() {
        AtomicBoolean reached = new AtomicBoolean();
        WebFilterChain chain = ex -> {
            reached.set(true);
            return Mono.empty();
        };

        filter.filter(exchange(), chain).block();

        assertThat(reached.get()).isTrue();
        verifyNoInteractions(redis);
    }
}
