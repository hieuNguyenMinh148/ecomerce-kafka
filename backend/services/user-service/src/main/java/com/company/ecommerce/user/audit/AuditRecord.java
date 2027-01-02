package com.company.ecommerce.user.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditRecord(UUID id, String actorId, String service, String method, String path, int status,
                          String correlationId, Instant occurredAt) {
}
