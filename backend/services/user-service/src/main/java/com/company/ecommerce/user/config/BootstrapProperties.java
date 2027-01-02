package com.company.ecommerce.user.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** First SUPER_ADMIN, created only when both values are provided (environment variables / Secrets Manager). */
@ConfigurationProperties(prefix = "app.bootstrap")
@Getter
@Setter
public class BootstrapProperties {

    private String adminEmail = "";
    private String adminPassword = "";
}
