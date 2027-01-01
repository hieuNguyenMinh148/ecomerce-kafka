package com.company.ecommerce.orchestrator.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Recovery loop. After a restart (or a lost response) the saga is driven from the database: overdue steps are
 * handled by their timeout policy and due shipment retries are started. Instances never collide
 * (FOR UPDATE SKIP LOCKED), so scaling the orchestrator out is safe.
 */
@Component
public class SagaTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(SagaTimeoutJob.class);

    private final SagaService sagaService;

    public SagaTimeoutJob(SagaService sagaService) {
        this.sagaService = sagaService;
    }

    @Scheduled(fixedDelayString = "${app.saga.scan-interval-ms:5000}")
    public void scan() {
        try {
            int timedOut = sagaService.processTimeouts();
            int retried = sagaService.processRetries();
            if (timedOut + retried > 0) {
                log.info("Saga scan handled {} timeouts and {} shipment retries", timedOut, retried);
            }
        } catch (Exception e) {
            log.warn("Saga scan failed, will retry: {}", e.toString());
        }
    }
}
