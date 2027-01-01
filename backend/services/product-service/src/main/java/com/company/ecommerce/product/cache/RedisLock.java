package com.company.ecommerce.product.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Minimal single-instance Redis lock with an owner token and an expiry. Used only to let one request refill a hot
 * cache entry (stampede protection). Correctness never depends on it: callers continue without the lock.
 */
@Component
public class RedisLock {

    private static final Logger log = LoggerFactory.getLogger(RedisLock.class);

    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    public RedisLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** @return the owner token, or null if the lock is held by someone else or Redis is unavailable */
    public String tryLock(String key, Duration ttl) {
        String token = UUID.randomUUID().toString();
        try {
            return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, ttl)) ? token : null;
        } catch (RuntimeException e) {
            log.warn("Lock acquisition failed for {}: {}", key, e.toString());
            return null;
        }
    }

    /** Releases only if we still own the lock (it may have expired and been taken by someone else). */
    public void unlock(String key, String token) {
        try {
            redis.execute(UNLOCK, List.of(key), token);
        } catch (RuntimeException e) {
            log.warn("Lock release failed for {} (it will expire): {}", key, e.toString());
        }
    }
}
