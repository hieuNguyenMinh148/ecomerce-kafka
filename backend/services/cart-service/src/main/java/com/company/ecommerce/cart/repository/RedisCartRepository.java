package com.company.ecommerce.cart.repository;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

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
        return guarded(() -> {
            Map<String, String> raw = hash().entries(key(userId));
            Map<UUID, Integer> result = new HashMap<>();
            raw.forEach((productId, quantity) -> result.put(UUID.fromString(productId), Integer.parseInt(quantity)));
            return result;
        });
    }

    @Override
    public int getQuantity(UUID userId, UUID productId) {
        return guarded(() -> {
            String value = hash().get(key(userId), productId.toString());
            return value == null ? 0 : Integer.parseInt(value);
        });
    }

    @Override
    public int lineCount(UUID userId) {
        return guarded(() -> {
            Long size = hash().size(key(userId));
            return size == null ? 0 : size.intValue();
        });
    }

    @Override
    public void setQuantity(UUID userId, UUID productId, int quantity) {
        guarded(() -> {
            String key = key(userId);
            hash().put(key, productId.toString(), Integer.toString(quantity));
            redis.expire(key, ttl);
            return null;
        });
    }

    @Override
    public void remove(UUID userId, UUID productId) {
        guarded(() -> {
            hash().delete(key(userId), productId.toString());
            return null;
        });
    }

    @Override
    public void clear(UUID userId) {
        guarded(() -> {
            redis.delete(key(userId));
            return null;
        });
    }

    /** The cart has no other store, so a Redis failure is reported as "try again later", not as a server bug. */
    private static <T> T guarded(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (DataAccessException e) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "Cart is temporarily unavailable", e);
        }
    }

    private HashOperations<String, String, String> hash() {
        return redis.opsForHash();
    }

    private static String key(UUID userId) {
        return PREFIX + userId;
    }
}
