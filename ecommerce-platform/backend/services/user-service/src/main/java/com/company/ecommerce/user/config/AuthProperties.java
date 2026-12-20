package com.company.ecommerce.user.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.auth")
@Getter
@Setter
public class AuthProperties {

    private int maxLoginAttempts = 5;
    private Duration loginLockout = Duration.ofMinutes(15);
    private Duration passwordResetTtl = Duration.ofMinutes(30);
}
