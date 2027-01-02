package com.company.ecommerce.common.security;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventHeaders;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Records every change attempted under /api/admin, successful or not, through the outbox.
 *
 * <p>Written after the request, in its own transaction: a crash in between loses the entry. Good enough to answer
 * "who did this", not a legal-grade ledger.</p>
 */
public class AdminAuditFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AdminAuditFilter.class);
    private static final Set<String> READ_ONLY = Set.of("GET", "HEAD", "OPTIONS");

    private final OutboxPublisher publisher;
    private final TransactionOperations transaction;
    private final String service;

    public AdminAuditFilter(OutboxPublisher publisher, TransactionOperations transaction, String service) {
        this.publisher = publisher;
        this.transaction = transaction;
        this.service = service;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return READ_ONLY.contains(request.getMethod()) || !request.getRequestURI().startsWith("/api/admin/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        int failedStatus = 0;
        boolean completed = false;
        try {
            chain.doFilter(request, response);
            completed = true;
        } catch (ServletException | RuntimeException e) {
            // A refused permission passes through here before Spring Security turns it into 403.
            failedStatus = isAccessDenied(e) ? 403 : 500;
            throw e;
        } finally {
            if (completed) {
                record(request, response.getStatus());
            } else if (failedStatus != 0) {
                record(request, failedStatus);
            }
        }
    }

    private static boolean isAccessDenied(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof AccessDeniedException) {
                return true;
            }
        }
        return false;
    }

    private void record(HttpServletRequest request, int status) {
        String actor = SecurityUtils.currentUserId().orElse(null);
        if (actor == null) {
            return;
        }
        try {
            AuditEntry entry = new AuditEntry(actor, service, request.getMethod(), request.getRequestURI(), status);
            EventEnvelope<AuditEntry> envelope = EventEnvelope.create("AdminActionRecorded", 1, actor, 0L,
                    MDC.get(EventHeaders.MDC_CORRELATION_ID), null, null, entry);
            transaction.executeWithoutResult(tx -> publisher.publish(
                    new OutboxMessage(Topics.AUDIT_EVENTS, "Audit", actor, actor, envelope)));
        } catch (RuntimeException e) {
            // The action already happened; failing the response now would only mislead the caller.
            log.error("Audit entry lost: {} {} by {} -> {}", request.getMethod(), request.getRequestURI(),
                    actor, status, e);
        }
    }
}
