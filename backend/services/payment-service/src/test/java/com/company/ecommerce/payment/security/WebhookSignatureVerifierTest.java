package com.company.ecommerce.payment.security;

import com.company.ecommerce.payment.config.PaymentProperties;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookSignatureVerifierTest {

    private static final String SECRET = "test-secret";
    private static final byte[] BODY = "{\"providerReference\":\"x\",\"status\":\"SUCCEEDED\"}"
            .getBytes(StandardCharsets.UTF_8);

    private WebhookSignatureVerifier verifier(String secret) {
        PaymentProperties properties = new PaymentProperties();
        properties.setWebhookSecret(secret);
        return new WebhookSignatureVerifier(properties);
    }

    @Test
    void acceptsTheCorrectSignature() {
        String header = "sha256=" + WebhookSignatureVerifier.sign(BODY, SECRET);

        assertThat(verifier(SECRET).isValid(BODY, header)).isTrue();
    }

    @Test
    void rejectsATamperedBody() {
        String header = "sha256=" + WebhookSignatureVerifier.sign(BODY, SECRET);
        byte[] tampered = "{\"providerReference\":\"x\",\"status\":\"FAILED\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(verifier(SECRET).isValid(tampered, header)).isFalse();
    }

    @Test
    void rejectsAWrongSecretAndMissingOrMalformedHeaders() {
        String header = "sha256=" + WebhookSignatureVerifier.sign(BODY, "other-secret");

        assertThat(verifier(SECRET).isValid(BODY, header)).isFalse();
        assertThat(verifier(SECRET).isValid(BODY, null)).isFalse();
        assertThat(verifier(SECRET).isValid(BODY, "md5=abc")).isFalse();
    }

    @Test
    void anUnconfiguredSecretRejectsEverything() {
        String header = "sha256=" + WebhookSignatureVerifier.sign(BODY, "some-key");

        assertThat(verifier("").isConfigured()).isFalse();
        assertThat(verifier("").isValid(BODY, header)).isFalse();
    }
}
