package com.company.ecommerce.user.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "app.jwt")
@Getter
@Setter
public class JwtProperties {

    private String issuer = "http://localhost:8081";
    private Duration accessTokenTtl = Duration.ofMinutes(15);
    private Duration refreshTokenTtl = Duration.ofDays(14);

    /** PKCS#8 PEM private key ("-----BEGIN PRIVATE KEY-----"). Never commit it. */
    private String privateKeyPem = "";

    /** Old public keys (X.509 PEM) still published in the JWKS during key rotation. */
    private List<String> additionalPublicKeysPem = new ArrayList<>();

    /** Development only. */
    private boolean allowEphemeralKey = false;
}
