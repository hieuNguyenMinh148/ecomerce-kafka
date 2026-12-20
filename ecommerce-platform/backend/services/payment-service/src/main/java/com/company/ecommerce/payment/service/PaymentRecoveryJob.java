package com.company.ecommerce.payment.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PaymentRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentRecoveryJob.class);

    private final PaymentService paymentService;

    public PaymentRecoveryJob(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Scheduled(fixedDelayString = "${app.payment.recovery-interval-ms:30000}")
    public void run() {
        try {
            paymentService.recoverStuck();
        } catch (Exception e) {
            log.warn("Payment recovery scan failed, will retry: {}", e.toString());
        }
    }
}
