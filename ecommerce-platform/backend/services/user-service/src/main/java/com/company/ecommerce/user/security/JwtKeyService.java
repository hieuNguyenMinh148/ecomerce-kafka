package com.company.ecommerce.user.security;

import com.company.ecommerce.user.config.JwtProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Holds the RS256 signing key. The key id ({@code kid}) is the RFC 7638 thumbprint of the public key, so rotating
 * the key automatically changes the kid. Old public keys stay in the JWKS through {@code additional-public-keys-pem}
 * until their tokens expire.
 */
@Component
public class JwtKeyService {

    private static final Logger log = LoggerFactory.getLogger(JwtKeyService.class);

    private final RSAPrivateKey privateKey;
    private final RSAPublicKey publicKey;
    private final String keyId;
    private final List<RSAPublicKey> additionalPublicKeys = new ArrayList<>();

    public JwtKeyService(JwtProperties properties) {
        if (StringUtils.hasText(properties.getPrivateKeyPem())) {
            this.privateKey = parsePrivateKey(properties.getPrivateKeyPem());
            this.publicKey = derivePublicKey(this.privateKey);
        } else if (properties.isAllowEphemeralKey()) {
            log.warn("No JWT private key configured: generating an EPHEMERAL key. Tokens die on restart. "
                    + "Development only.");
            KeyPair pair = generateKeyPair();
            this.privateKey = (RSAPrivateKey) pair.getPrivate();
            this.publicKey = (RSAPublicKey) pair.getPublic();
        } else {
            throw new IllegalStateException(
                    "app.jwt.private-key-pem (JWT_PRIVATE_KEY) is required. Set app.jwt.allow-ephemeral-key=true "
                            + "only for local development.");
        }
        this.keyId = thumbprint(this.publicKey);
        properties.getAdditionalPublicKeysPem().forEach(pem -> additionalPublicKeys.add(parsePublicKey(pem)));
        log.info("JWT signing key loaded, kid={}", keyId);
    }

    public RSAPublicKey publicKey() {
        return publicKey;
    }

    public String keyId() {
        return keyId;
    }

    /** Full JWK including the private part: used only to sign. */
    public RSAKey signingJwk() {
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(keyId)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build();
    }

    /** Public JWKS document (never contains private material). */
    public Map<String, Object> jwks() {
        List<JWK> keys = new ArrayList<>();
        keys.add(publicJwk(publicKey));
        additionalPublicKeys.forEach(key -> keys.add(publicJwk(key)));
        return new JWKSet(keys).toJSONObject();
    }

    private static JWK publicJwk(RSAPublicKey key) {
        return new RSAKey.Builder(key)
                .keyID(thumbprint(key))
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build();
    }

    private static String thumbprint(RSAPublicKey key) {
        try {
            return new RSAKey.Builder(key).build().computeThumbprint().toString();
        } catch (JOSEException e) {
            throw new IllegalStateException("Cannot compute key thumbprint", e);
        }
    }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot generate RSA key", e);
        }
    }

    private static RSAPrivateKey parsePrivateKey(String pem) {
        byte[] der = decodePem(pem, "PRIVATE KEY");
        try {
            return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (GeneralSecurityException | ClassCastException e) {
            throw new IllegalStateException("Invalid JWT private key (expected an RSA PKCS#8 PEM)", e);
        }
    }

    private static RSAPublicKey parsePublicKey(String pem) {
        byte[] der = decodePem(pem, "PUBLIC KEY");
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (GeneralSecurityException | ClassCastException e) {
            throw new IllegalStateException("Invalid additional JWT public key (expected an RSA X.509 PEM)", e);
        }
    }

    private static RSAPublicKey derivePublicKey(RSAPrivateKey key) {
        if (!(key instanceof RSAPrivateCrtKey crt)) {
            throw new IllegalStateException("JWT private key must be an RSA CRT key");
        }
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(crt.getModulus(), crt.getPublicExponent()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot derive public key", e);
        }
    }

    /** Accepts real newlines or the literal two characters backslash-n (handy in environment variables). */
    private static byte[] decodePem(String pem, String type) {
        String base64 = pem.replace("\\n", "\n")
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "")
                .replaceAll("\\s", "");
        try {
            return Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid PEM for " + type, e);
        }
    }
}
