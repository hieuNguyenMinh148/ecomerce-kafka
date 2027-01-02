package com.company.ecommerce.user.audit;

import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Append only: there is deliberately no update or delete. */
@Repository
public class AuditRepository {

    private final JdbcTemplate jdbc;

    public AuditRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Safe to repeat: the event id is the key. */
    public void add(AuditRecord record) {
        jdbc.update("""
                        INSERT INTO audit_log (id, actor_id, service, method, path, status, correlation_id, occurred_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING
                        """,
                record.id(), record.actorId(), record.service(), record.method(), cut(record.path(), 500),
                record.status(), cut(record.correlationId(), 100), record.occurredAt().atOffset(ZoneOffset.UTC));
    }

    public PageResponse<AuditRecord> find(String actorId, int page, int size) {
        int limit = Math.min(Math.max(size, 1), PageRequests.MAX_SIZE);
        int number = Math.max(page, 0);
        String where = actorId == null ? "" : " WHERE actor_id = ?";
        List<Object> args = new ArrayList<>();
        if (actorId != null) {
            args.add(actorId);
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM audit_log" + where, Long.class, args.toArray());
        args.add(limit);
        args.add((long) number * limit);
        List<AuditRecord> content = jdbc.query(
                "SELECT * FROM audit_log" + where + " ORDER BY occurred_at DESC, id LIMIT ? OFFSET ?",
                (rs, row) -> new AuditRecord(rs.getObject("id", UUID.class), rs.getString("actor_id"),
                        rs.getString("service"), rs.getString("method"), rs.getString("path"), rs.getInt("status"),
                        rs.getString("correlation_id"),
                        rs.getObject("occurred_at", OffsetDateTime.class).toInstant()),
                args.toArray());
        return new PageResponse<>(content, number, limit, total, (int) ((total + limit - 1) / limit));
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
