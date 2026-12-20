package com.company.ecommerce.user.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Denylist of access-token ids (jti) revoked by logout. Entries live only as long as the token would.
 * Best effort: if Redis is down the check fails open (access tokens are short-lived anyway).
 */
@Component
public class RevokedTokenStore {

    private static final Logger log = LoggerFactory.getLogger(RevokedTokenStore.class);
    private static final String PREFIX = "revoked:jti:";

    private final StringRedisTemplate redis;

    public RevokedTokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void revoke(String jti, Duration remainingLifetime) {
        if (remainingLifetime.isNegative() || remainingLifetime.isZero()) {
            return;
        }
        try {
            redis.opsForValue().set(PREFIX + jti, "1", remainingLifetime);
        } catch (RuntimeException e) {
            log.warn("Could not record revoked token in Redis: {}", e.toString());
        }
    }

    public boolean isRevoked(String jti) {
        try {
            return Boolean.TRUE.equals(redis.hasKey(PREFIX + jti));
        } catch (RuntimeException e) {
            log.warn("Revoked-token lookup failed, allowing token: {}", e.toString());
            return false;
        }
    }
}
