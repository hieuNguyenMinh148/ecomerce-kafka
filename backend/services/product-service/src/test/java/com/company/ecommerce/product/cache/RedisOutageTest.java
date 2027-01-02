package com.company.ecommerce.product.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** ARCHITECTURE section 5: the catalog keeps working from the database while Redis is down. */
class RedisOutageTest {

    @Test
    void cacheAndLockFailOpen() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));
        when(redis.delete(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        CatalogCache cache = new CatalogCache(redis, new ObjectMapper(), Duration.ofMinutes(10), Duration.ofMinutes(30));

        assertThat(cache.getProduct(UUID.randomUUID())).isEmpty();
        assertThat(cache.getCategoryTree()).isEmpty();
        assertThatCode(() -> cache.evictProduct(UUID.randomUUID())).doesNotThrowAnyException();
        assertThat(new RedisLock(redis).tryLock("lock:x", Duration.ofSeconds(5))).isNull();
    }
}
