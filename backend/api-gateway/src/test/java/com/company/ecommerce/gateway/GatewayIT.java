package com.company.ecommerce.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

/**
 * The gateway's own behaviour against a real Redis. Backend services are NOT running: requests that pass the
 * gateway's checks fail with a 5xx while proxying, which is enough to tell "let through" from "stopped at the door".
 */
@SpringBootTest
@Testcontainers
class GatewayIT {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
    }

    @Autowired ApplicationContext context;
    @Autowired ReactiveStringRedisTemplate redis;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient()
                .baseUrl("http://localhost:8080") // CORS compares Origin with the request's scheme, host and port
                .build();
    }

    private static void assertPassedTheGateway(int status) {
        assertThat(status).as("status after the gateway checks").isNotIn(401, 403, 429);
    }

    @Test
    void protectedApiWithoutATokenIsRejected() {
        client.get().uri("/api/orders").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void publicCatalogNeedsNoToken() {
        client.get().uri("/api/products").exchange().expectStatus().value(GatewayIT::assertPassedTheGateway);
    }

    @Test
    void aShopperCannotReachAdminPaths() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                .get().uri("/api/admin/orders").exchange().expectStatus().isForbidden();
    }

    @Test
    void staffReachTheAdminPaths() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .get().uri("/api/admin/orders").exchange().expectStatus().value(GatewayIT::assertPassedTheGateway);
    }

    @Test
    void aShopperCanReachOrdinaryApiPaths() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                .get().uri("/api/orders").exchange().expectStatus().value(GatewayIT::assertPassedTheGateway);
    }

    @Test
    void aRevokedTokenIsRejectedEvenThoughItsSignatureIsValid() {
        redis.opsForValue().set("revoked:jti:abc-1", "1").block();

        client.mutateWith(mockJwt().jwt(jwt -> jwt.claim("jti", "abc-1"))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                .get().uri("/api/orders").exchange().expectStatus().isUnauthorized();

        client.mutateWith(mockJwt().jwt(jwt -> jwt.claim("jti", "abc-2"))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                .get().uri("/api/orders").exchange().expectStatus().value(GatewayIT::assertPassedTheGateway);
    }

    @Test
    void anUnreachableServiceIsAnsweredWithTheFallback() {
        client.get().uri("/api/products").exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().valueEquals("Retry-After", "10")
                .expectBody()
                .jsonPath("$.code").isEqualTo("SERVICE_UNAVAILABLE")
                .jsonPath("$.path").isEqualTo("/api/products");
    }

    @Test
    void actuatorEndpointsAreNotExposed() {
        client.get().uri("/actuator/prometheus").exchange().expectStatus().isUnauthorized();
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .get().uri("/actuator/prometheus").exchange().expectStatus().isForbidden();
    }

    @Test
    void correlationIdIsEchoedAndGenerated() {
        client.get().uri("/api/products").header("X-Correlation-Id", "abc-12345678").exchange()
                .expectHeader().valueEquals("X-Correlation-Id", "abc-12345678");
        client.get().uri("/api/products").exchange()
                .expectHeader().exists("X-Correlation-Id");
    }

    @Test
    void corsPreflightIsAnsweredForAnAllowedOrigin() {
        client.options().uri("/api/products")
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "GET")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "http://localhost:3000");
    }

    @Test
    void anUnknownOriginGetsNoCorsHeaders() {
        client.options().uri("/api/products")
                .header("Origin", "https://evil.example")
                .header("Access-Control-Request-Method", "GET")
                .exchange()
                .expectHeader().doesNotExist("Access-Control-Allow-Origin");
    }

    @Test
    void floodingTheAuthEndpointsIsAnsweredWith429() {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            client.post().uri("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                    .bodyValue("{\"refreshToken\":\"x\"}")
                    .exchange()
                    .expectStatus().value(statuses::add);
        }

        assertThat(statuses).contains(429);
        assertThat(statuses.get(0)).isNotEqualTo(429);
    }
}
