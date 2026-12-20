package com.company.ecommerce.orchestrator.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** Timeouts and retry policy of the order saga (section 6.3 of the architecture document). */
@ConfigurationProperties(prefix = "app.saga")
@Getter
@Setter
public class SagaProperties {

    private Duration inventoryTimeout = Duration.ofSeconds(30);
    private Duration paymentTimeout = Duration.ofMinutes(15);
    private Duration confirmTimeout = Duration.ofSeconds(30);
    private Duration shipmentTimeout = Duration.ofSeconds(60);
    private Duration orderTimeout = Duration.ofSeconds(60);
    private Duration compensationTimeout = Duration.ofSeconds(60);

    /** After this many failed shipment attempts the saga stops and asks a human (NEEDS_REVIEW). */
    private int maxShipmentRetries = 5;
    private Duration shipmentRetryBaseDelay = Duration.ofSeconds(5);
    private Duration shipmentRetryMaxDelay = Duration.ofMinutes(5);
}
