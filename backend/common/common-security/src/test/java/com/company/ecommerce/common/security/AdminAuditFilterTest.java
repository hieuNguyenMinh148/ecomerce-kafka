package com.company.ecommerce.common.security;

import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionOperations;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class AdminAuditFilterTest {

    private final OutboxPublisher publisher = mock(OutboxPublisher.class);
    private final AdminAuditFilter filter =
            new AdminAuditFilter(publisher, TransactionOperations.withoutTransaction(), "test-service");

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    private static String login() {
        String id = UUID.randomUUID().toString();
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(id, "n/a", "x"));
        return id;
    }

    private AuditEntry recorded() {
        ArgumentCaptor<OutboxMessage> message = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(publisher).publish(message.capture());
        return (AuditEntry) message.getValue().envelope().payload();
    }

    @Test
    void recordsWhoChangedWhat() throws Exception {
        String admin = login();

        filter.doFilter(new MockHttpServletRequest("POST", "/api/admin/products"),
                new MockHttpServletResponse(), new MockFilterChain());

        assertThat(recorded()).isEqualTo(
                new AuditEntry(admin, "test-service", "POST", "/api/admin/products", 200));
    }

    @Test
    void recordsARefusedAttempt() {
        login();

        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("DELETE", "/api/admin/products/1"),
                new MockHttpServletResponse(), (request, response) -> {
                    throw new AccessDeniedException("no");
                })).isInstanceOf(AccessDeniedException.class);

        assertThat(recorded().status()).isEqualTo(403);
    }

    @Test
    void ignoresReadsAndShopperPaths() throws Exception {
        login();

        filter.doFilter(new MockHttpServletRequest("GET", "/api/admin/products"),
                new MockHttpServletResponse(), new MockFilterChain());
        filter.doFilter(new MockHttpServletRequest("POST", "/api/orders"),
                new MockHttpServletResponse(), new MockFilterChain());

        verifyNoInteractions(publisher);
    }
}
