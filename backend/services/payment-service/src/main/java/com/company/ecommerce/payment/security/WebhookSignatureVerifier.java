package com.company.ecommerce.payment.security;

import com.company.ecommerce.payment.config.PaymentProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Verifies {@code X-Signature: sha256=<hex>}, an HMAC-SHA256 of the raw request body, in constant time. */
@Component
public class WebhookSignatureVerifier {

    private static final String PREFIX = "sha256=";

    private final PaymentProperties properties;

    public WebhookSignatureVerifier(PaymentProperties properties) {
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.getWebhookSecret() != null && !properties.getWebhookSecret().isBlank();
    }

    public boolean isValid(byte[] body, String signatureHeader) {
        if (!isConfigured() || signatureHeader == null || !signatureHeader.startsWith(PREFIX)) {
            return false;
        }
        byte[] expected = sign(body, properties.getWebhookSecret()).getBytes(StandardCharsets.UTF_8);
        byte[] actual = signatureHeader.substring(PREFIX.length()).trim().toLowerCase()
                .getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    /** Exposed for tests and for tooling that needs to call the webhook. */
    public static String sign(byte[] body, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 not available", e);
        }
    }
}
