package com.company.ecommerce.cart.repository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One Redis hash per user: {@code cart:{userId}}, field = product id, value = quantity. The key expires after the
 * configured idle time and the expiry is renewed on every write. Redis is the only store: a lost cart is acceptable,
 * an order is never lost because orders live in PostgreSQL.
 */
@Repository
public class RedisCartRepository implements CartRepository {

    private static final String PREFIX = "cart:";

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RedisCartRepository(StringRedisTemplate redis, @Value("${app.cart.ttl:7d}") Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    @Override
    public Map<UUID, Integer> findAll(UUID userId) {
        Map<String, String> raw = hash().entries(key(userId));
        Map<UUID, Integer> result = new HashMap<>();
        raw.forEach((productId, quantity) -> result.put(UUID.fromString(productId), Integer.parseInt(quantity)));
        return result;
    }

    @Override
    public int getQuantity(UUID userId, UUID productId) {
        String value = hash().get(key(userId), productId.toString());
        return value == null ? 0 : Integer.parseInt(value);
    }

    @Override
    public int lineCount(UUID userId) {
        Long size = hash().size(key(userId));
        return size == null ? 0 : size.intValue();
    }

    @Override
    public void setQuantity(UUID userId, UUID productId, int quantity) {
        String key = key(userId);
        hash().put(key, productId.toString(), Integer.toString(quantity));
        redis.expire(key, ttl);
    }

    @Override
    public void remove(UUID userId, UUID productId) {
        hash().delete(key(userId), productId.toString());
    }

    @Override
    public void clear(UUID userId) {
        redis.delete(key(userId));
    }

    private HashOperations<String, String, String> hash() {
        return redis.opsForHash();
    }

    private static String key(UUID userId) {
        return PREFIX + userId;
    }
}
