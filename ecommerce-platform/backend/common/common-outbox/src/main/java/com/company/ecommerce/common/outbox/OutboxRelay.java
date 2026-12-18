package com.company.ecommerce.common.outbox;

import com.company.ecommerce.common.events.EventHeaders;
import com.company.ecommerce.common.events.EventJson;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Polling publisher. Each poll runs in one transaction that first takes a PostgreSQL advisory lock, so only one
 * relay instance publishes at a time and events of the same aggregate keep their order.
 *
 * <p>Delivery is at-least-once: if the process dies after Kafka acknowledged but before the commit, the rows are
 * sent again. Consumers must be idempotent (see {@link IdempotentConsumer}).</p>
 */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository repository;
    private final TransactionTemplate transactionTemplate;
    private final KafkaTemplate<String, String> kafka;
    private final OutboxProperties properties;
    private final Counter publishedCounter;
    private final Counter failedCounter;

    public OutboxRelay(OutboxRepository repository,
                       PlatformTransactionManager transactionManager,
                       KafkaTemplate<String, String> kafka,
                       OutboxProperties properties,
                       MeterRegistry meterRegistry) {
        this.repository = repository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.kafka = kafka;
        this.properties = properties;
        this.publishedCounter = Counter.builder("outbox.published")
                .description("Outbox rows successfully published to Kafka")
                .register(meterRegistry);
        this.failedCounter = Counter.builder("outbox.publish.failures")
                .description("Outbox rows that failed to publish")
                .register(meterRegistry);
        Gauge.builder("outbox.pending", repository, OutboxRepository::countPending)
                .description("Outbox rows waiting to be published")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${app.outbox.relay.poll-interval-ms:200}")
    public void scheduledPoll() {
        try {
            int sent;
            do {
                sent = pollOnce();
            } while (sent >= properties.getRelay().getBatchSize());
        } catch (Exception e) {
            log.warn("Outbox poll failed, will retry: {}", e.toString());
        }
    }

    @Scheduled(fixedDelayString = "${app.outbox.cleanup.interval-ms:3600000}",
            initialDelayString = "${app.outbox.cleanup.interval-ms:3600000}")
    public void cleanup() {
        try {
            int deleted = repository.deletePublishedOlderThanDays(properties.getCleanup().getRetentionDays());
            if (deleted > 0) {
                log.info("Outbox cleanup removed {} published rows", deleted);
            }
        } catch (Exception e) {
            log.warn("Outbox cleanup failed: {}", e.toString());
        }
    }

    /**
     * Publishes one batch.
     *
     * @return number of rows published; 0 if another instance holds the lock or nothing is pending
     */
    public int pollOnce() {
        Integer published = transactionTemplate.execute(status -> {
            if (!repository.tryAdvisoryXactLock(properties.getRelay().getAdvisoryLockKey())) {
                return 0;
            }
            List<OutboxRecord> batch = repository.fetchUnpublished(properties.getRelay().getBatchSize());
            if (batch.isEmpty()) {
                return 0;
            }

            List<CompletableFuture<SendResult<String, String>>> futures = new ArrayList<>(batch.size());
            for (OutboxRecord record : batch) {
                futures.add(kafka.send(toProducerRecord(record)));
            }

            List<Long> publishedIds = new ArrayList<>(batch.size());
            for (int i = 0; i < batch.size(); i++) {
                OutboxRecord record = batch.get(i);
                try {
                    futures.get(i).get(properties.getRelay().getSendTimeoutMs(), TimeUnit.MILLISECONDS);
                    publishedIds.add(record.id());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    repository.recordFailure(record.id(), "interrupted");
                    failedCounter.increment();
                    break;
                } catch (Exception e) {
                    log.warn("Failed to publish outbox row {} to {}: {}", record.id(), record.topic(), e.toString());
                    repository.recordFailure(record.id(), e.toString());
                    failedCounter.increment();
                    // Stop at the first failure: later rows stay unpublished so the next poll keeps the order.
                    break;
                }
            }

            repository.markPublished(publishedIds);
            publishedCounter.increment(publishedIds.size());
            return publishedIds.size();
        });
        return published == null ? 0 : published;
    }

    private ProducerRecord<String, String> toProducerRecord(OutboxRecord record) {
        ProducerRecord<String, String> producerRecord =
                new ProducerRecord<>(record.topic(), record.partitionKey(), record.payload());
        producerRecord.headers().add(EventHeaders.EVENT_ID, bytes(record.eventId().toString()));
        producerRecord.headers().add(EventHeaders.EVENT_TYPE, bytes(record.eventType()));
        producerRecord.headers().add(EventHeaders.EVENT_VERSION, bytes(String.valueOf(record.eventVersion())));
        Map<String, String> extra = EventJson.readStringMap(record.headers());
        extra.forEach((name, value) -> producerRecord.headers().add(name, bytes(value)));
        return producerRecord;
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
