package com.company.ecommerce.common.observability;

import com.company.ecommerce.common.events.EventHeaders;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Accepts an incoming {@code X-Correlation-Id} (only if it is a safe token, to avoid log injection),
 * otherwise generates one. The id is placed in the MDC and echoed on the response.
 */
public class CorrelationIdFilter extends OncePerRequestFilter {

    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9._-]{8,64}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String incoming = request.getHeader(EventHeaders.CORRELATION_ID);
        String id = (incoming != null && SAFE_ID.matcher(incoming).matches())
                ? incoming
                : UUID.randomUUID().toString();

        MDC.put(EventHeaders.MDC_CORRELATION_ID, id);
        response.setHeader(EventHeaders.CORRELATION_ID, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(EventHeaders.MDC_CORRELATION_ID);
        }
    }
}
