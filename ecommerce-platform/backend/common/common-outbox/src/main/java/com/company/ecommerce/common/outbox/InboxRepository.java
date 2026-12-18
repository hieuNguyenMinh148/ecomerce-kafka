package com.company.ecommerce.common.outbox;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

/** JDBC access to the {@code inbox} table (idempotent consumer bookkeeping). */
public class InboxRepository {

    private final JdbcTemplate jdbc;

    public InboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return true if this (consumer, event) pair was recorded now, false if it was already processed */
    public boolean markProcessed(String consumer, UUID eventId) {
        int inserted = jdbc.update("""
                INSERT INTO inbox (consumer, event_id) VALUES (?, ?)
                ON CONFLICT (consumer, event_id) DO NOTHING
                """, consumer, eventId);
        return inserted == 1;
    }
}
