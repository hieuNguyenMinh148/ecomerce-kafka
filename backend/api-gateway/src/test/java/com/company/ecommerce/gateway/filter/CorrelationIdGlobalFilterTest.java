package com.company.ecommerce.gateway.filter;

import com.company.ecommerce.common.events.EventHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdGlobalFilterTest {

    private final CorrelationIdGlobalFilter filter = new CorrelationIdGlobalFilter();

    private ServerWebExchange run(MockServerHttpRequest.BaseBuilder<?> request, AtomicReference<ServerWebExchange> seen) {
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        GatewayFilterChain chain = downstream -> {
            seen.set(downstream);
            return Mono.empty();
        };
        filter.filter(exchange, chain).block();
        exchange.getResponse().setComplete().block();
        return exchange;
    }

    @Test
    void keepsASafeIncomingIdAndEchoesItOnTheResponse() {
        AtomicReference<ServerWebExchange> seen = new AtomicReference<>();

        ServerWebExchange exchange = run(MockServerHttpRequest.get("/api/orders")
                .header(EventHeaders.CORRELATION_ID, "abc-12345678"), seen);

        assertThat(seen.get().getRequest().getHeaders().getFirst(EventHeaders.CORRELATION_ID))
                .isEqualTo("abc-12345678");
        assertThat(exchange.getResponse().getHeaders().get(EventHeaders.CORRELATION_ID))
                .containsExactly("abc-12345678");
    }

    @Test
    void replacesAnUnsafeIdWithAGeneratedOne() {
        AtomicReference<ServerWebExchange> seen = new AtomicReference<>();

        run(MockServerHttpRequest.get("/api/orders").header(EventHeaders.CORRELATION_ID, "bad id; drop"), seen);

        assertThat(seen.get().getRequest().getHeaders().getFirst(EventHeaders.CORRELATION_ID))
                .matches("^[A-Za-z0-9._-]{8,64}$");
    }

    @Test
    void generatesAnIdWhenTheClientSentNone() {
        AtomicReference<ServerWebExchange> seen = new AtomicReference<>();

        ServerWebExchange exchange = run(MockServerHttpRequest.get("/api/orders"), seen);

        String forwarded = seen.get().getRequest().getHeaders().getFirst(EventHeaders.CORRELATION_ID);
        assertThat(forwarded).isNotBlank();
        assertThat(exchange.getResponse().getHeaders().getFirst(EventHeaders.CORRELATION_ID)).isEqualTo(forwarded);
    }
}
