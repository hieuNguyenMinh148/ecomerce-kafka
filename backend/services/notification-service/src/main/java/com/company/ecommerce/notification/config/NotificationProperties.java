package com.company.ecommerce.notification.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.notification")
@Getter
@Setter
public class NotificationProperties {

    private String emailProvider = "log";
    private String from = "no-reply@example.com";
    private String frontendUrl = "http://localhost:3000";

    /** Send attempts per notification (the first send counts as one). */
    private int maxAttempts = 5;

    /** A notification not delivered after this long is picked up by the retry job. */
    private Duration retryAfter = Duration.ofSeconds(60);
}
