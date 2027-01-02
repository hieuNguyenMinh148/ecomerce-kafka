package com.company.ecommerce.common.security;

/** Payload of an audit event. Request bodies are left out on purpose: they can hold passwords or personal data. */
public record AuditEntry(String actorId, String service, String method, String path, int status) {
}
