package com.company.ecommerce.inventory.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Safety net: gives stock back when a saga never completed (for example the payment never arrived). */
@Component
public class ReservationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);

    private final InventoryService inventoryService;

    public ReservationExpiryJob(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @Scheduled(fixedDelayString = "${app.inventory.expiry-scan-interval-ms:30000}")
    public void expire() {
        try {
            int expired = inventoryService.expireOverdue();
            if (expired > 0) {
                log.info("Expired {} overdue reservations", expired);
            }
        } catch (Exception e) {
            log.warn("Reservation expiry scan failed, will retry: {}", e.toString());
        }
    }
}
