package com.company.ecommerce.common.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Runs a handler at most once per (consumer, eventId). The inbox row and the handler's database changes commit
 * together; if the handler throws, both roll back and the message can be retried.
 */
public class IdempotentConsumer {

    private static final Logger log = LoggerFactory.getLogger(IdempotentConsumer.class);

    private final InboxRepository inbox;

    public IdempotentConsumer(InboxRepository inbox) {
        this.inbox = inbox;
    }

    /** @return true if the handler ran, false if the event was a duplicate */
    @Transactional
    public boolean process(String consumerName, UUID eventId, Runnable handler) {
        if (!inbox.markProcessed(consumerName, eventId)) {
            log.debug("Skipping duplicate event {} for consumer {}", eventId, consumerName);
            return false;
        }
        handler.run();
        return true;
    }
}
