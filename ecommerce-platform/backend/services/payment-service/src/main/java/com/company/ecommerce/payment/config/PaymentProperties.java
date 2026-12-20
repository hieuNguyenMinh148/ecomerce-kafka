package com.company.ecommerce.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.payment")
@Getter
@Setter
public class PaymentProperties {

    private String provider = "mock";

    /** HMAC key shared with the provider. Empty disables the webhook endpoint. */
    private String webhookSecret = "";

    /** After this many provider calls without an answer the payment is failed (or the refund marked failed). */
    private int maxChargeAttempts = 5;

    /** A payment waiting longer than this for us is picked up by the recovery job. */
    private Duration staleAfter = Duration.ofSeconds(60);
}
