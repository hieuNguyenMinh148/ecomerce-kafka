package com.company.ecommerce.common.outbox;

import com.company.ecommerce.common.events.EventEnvelope;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.List;
import java.util.UUID;

/** JDBC access to the {@code outbox} table. */
public class OutboxRepository {

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public OutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    public void insert(OutboxMessage message, String envelopeJson, String headersJson) {
        EventEnvelope<?> envelope = message.envelope();
        jdbc.update("""
                        INSERT INTO outbox (event_id, aggregate_type, aggregate_id, event_type, event_version,
                                            topic, partition_key, payload, headers)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb)
                        """,
                envelope.eventId(),
                message.aggregateType(),
                message.aggregateId(),
                envelope.eventType(),
                envelope.eventVersion(),
                message.topic(),
                message.partitionKey(),
                envelopeJson,
                headersJson);
    }

    /** Transaction-scoped advisory lock: released automatically on commit or rollback. */
    public boolean tryAdvisoryXactLock(long key) {
        Boolean acquired = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, key);
        return Boolean.TRUE.equals(acquired);
    }

    public List<OutboxRecord> fetchUnpublished(int limit) {
        return jdbc.query("""
                        SELECT id, event_id, event_type, event_version, topic, partition_key,
                               payload::text AS payload, headers::text AS headers, attempts
                        FROM outbox
                        WHERE published_at IS NULL
                        ORDER BY id
                        LIMIT ?
                        """,
                (rs, rowNum) -> new OutboxRecord(
                        rs.getLong("id"),
                        rs.getObject("event_id", UUID.class),
                        rs.getString("event_type"),
                        rs.getInt("event_version"),
                        rs.getString("topic"),
                        rs.getString("partition_key"),
                        rs.getString("payload"),
                        rs.getString("headers"),
                        rs.getInt("attempts")),
                limit);
    }

    public void markPublished(List<Long> ids) {
        if (ids.isEmpty()) {
            return;
        }
        named.update("UPDATE outbox SET published_at = now() WHERE id IN (:ids)",
                new MapSqlParameterSource("ids", ids));
    }

    public void recordFailure(long id, String error) {
        jdbc.update("UPDATE outbox SET attempts = attempts + 1, last_error = ? WHERE id = ?",
                truncate(error, 2000), id);
    }

    public long countPending() {
        Long count = jdbc.queryForObject("SELECT count(*) FROM outbox WHERE published_at IS NULL", Long.class);
        return count == null ? 0 : count;
    }

    public int deletePublishedOlderThanDays(int days) {
        return jdbc.update("""
                DELETE FROM outbox
                WHERE published_at IS NOT NULL
                  AND published_at < now() - (? * interval '1 day')
                """, days);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
