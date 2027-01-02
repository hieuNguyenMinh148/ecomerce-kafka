package com.company.ecommerce.common.observability;

import com.company.ecommerce.common.events.EventHeaders;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    void keepsSafeIncomingIdAndClearsMdcAfterwards() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(EventHeaders.CORRELATION_ID, "abc-12345678");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInChain = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) ->
                seenInChain.set(MDC.get(EventHeaders.MDC_CORRELATION_ID)));

        assertThat(seenInChain.get()).isEqualTo("abc-12345678");
        assertThat(response.getHeader(EventHeaders.CORRELATION_ID)).isEqualTo("abc-12345678");
        assertThat(MDC.get(EventHeaders.MDC_CORRELATION_ID)).isNull();
    }

    @Test
    void replacesUnsafeIncomingId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(EventHeaders.CORRELATION_ID, "bad id\nwith newline");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeader(EventHeaders.CORRELATION_ID))
                .isNotBlank()
                .doesNotContain("\n")
                .matches("^[A-Za-z0-9._-]{8,64}$");
    }

    @Test
    void generatesIdWhenMissing() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> { });

        assertThat(response.getHeader(EventHeaders.CORRELATION_ID)).isNotBlank();
    }

    @Test
    void correlationContextRestoresPreviousValue() {
        MDC.put(EventHeaders.MDC_CORRELATION_ID, "outer-1234");
        try (CorrelationContext.Scope ignored = CorrelationContext.open("inner-5678")) {
            assertThat(CorrelationContext.current()).isEqualTo("inner-5678");
        }
        assertThat(CorrelationContext.current()).isEqualTo("outer-1234");
        MDC.clear();
    }
}
