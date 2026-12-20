package com.company.ecommerce.user.security;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.user.config.AuthProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brute-force protection per (client IP, email). Counters live in Redis so all instances share them; if Redis is
 * unavailable an in-memory counter keeps the endpoint protected (per instance) instead of failing open.
 */
@Component
public class LoginAttemptLimiter {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptLimiter.class);
    private static final String PREFIX = "rl:login:";

    private static final class LocalCounter {
        int count;
        Instant expiresAt;
    }

    private final StringRedisTemplate redis;
    private final AuthProperties properties;
    private final Map<String, LocalCounter> local = new ConcurrentHashMap<>();

    public LoginAttemptLimiter(StringRedisTemplate redis, AuthProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public void assertAllowed(String subject) {
        if (attempts(redisKey(subject), subject) >= properties.getMaxLoginAttempts()) {
            throw new BusinessException(ErrorCode.RATE_LIMITED, "Too many failed attempts. Try again later.");
        }
    }

    public void recordFailure(String subject) {
        String key = redisKey(subject);
        try {
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, properties.getLoginLockout());
            }
        } catch (RuntimeException e) {
            log.warn("Redis unavailable for login limiter, using local counter: {}", e.toString());
            incrementLocal(subject);
        }
    }

    public void reset(String subject) {
        local.remove(subject);
        try {
            redis.delete(redisKey(subject));
        } catch (RuntimeException e) {
            log.warn("Could not reset login counter in Redis: {}", e.toString());
        }
    }

    private long attempts(String key, String subject) {
        try {
            String value = redis.opsForValue().get(key);
            return value == null ? 0 : Long.parseLong(value);
        } catch (RuntimeException e) {
            log.warn("Redis unavailable for login limiter, using local counter: {}", e.toString());
            return localAttempts(subject);
        }
    }

    private long localAttempts(String subject) {
        LocalCounter counter = local.get(subject);
        if (counter == null || counter.expiresAt.isBefore(Instant.now())) {
            return 0;
        }
        return counter.count;
    }

    private void incrementLocal(String subject) {
        Instant now = Instant.now();
        local.compute(subject, (k, current) -> {
            if (current == null || current.expiresAt.isBefore(now)) {
                LocalCounter fresh = new LocalCounter();
                fresh.count = 1;
                fresh.expiresAt = now.plus(properties.getLoginLockout());
                return fresh;
            }
            current.count++;
            return current;
        });
    }

    /** Hash the subject so e-mail addresses are not stored in Redis keys. */
    private static String redisKey(String subject) {
        return PREFIX + TokenHasher.sha256Hex(subject).substring(0, 32);
    }
}
