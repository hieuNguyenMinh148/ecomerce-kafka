package com.company.ecommerce.product.cache;

import com.company.ecommerce.product.dto.response.CategoryNode;
import com.company.ecommerce.product.dto.response.ProductResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Cache-aside storage for products and the category tree. Fail-open: every Redis problem is logged and treated as
 * a cache miss, so the catalog keeps working from PostgreSQL. TTLs get random jitter to avoid synchronized expiry.
 */
@Component
public class CatalogCache {

    private static final Logger log = LoggerFactory.getLogger(CatalogCache.class);
    private static final String PRODUCT_PREFIX = "product:";
    private static final String CATEGORY_TREE_KEY = "category:tree";

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final Duration productTtl;
    private final Duration categoryTtl;

    public CatalogCache(StringRedisTemplate redis,
                        ObjectMapper mapper,
                        @Value("${app.cache.product-ttl:10m}") Duration productTtl,
                        @Value("${app.cache.category-ttl:30m}") Duration categoryTtl) {
        this.redis = redis;
        this.mapper = mapper;
        this.productTtl = productTtl;
        this.categoryTtl = categoryTtl;
    }

    public Optional<ProductResponse> getProduct(UUID id) {
        try {
            String json = redis.opsForValue().get(PRODUCT_PREFIX + id);
            return json == null ? Optional.empty() : Optional.of(mapper.readValue(json, ProductResponse.class));
        } catch (Exception e) {
            log.warn("Product cache read failed for {}: {}", id, e.toString());
            return Optional.empty();
        }
    }

    public void putProduct(ProductResponse product) {
        try {
            redis.opsForValue().set(PRODUCT_PREFIX + product.id(), mapper.writeValueAsString(product),
                    withJitter(productTtl));
        } catch (Exception e) {
            log.warn("Product cache write failed for {}: {}", product.id(), e.toString());
        }
    }

    public void evictProduct(UUID id) {
        try {
            redis.delete(PRODUCT_PREFIX + id);
        } catch (RuntimeException e) {
            log.warn("Product cache evict failed for {} (entry expires by TTL): {}", id, e.toString());
        }
    }

    public Optional<List<CategoryNode>> getCategoryTree() {
        try {
            String json = redis.opsForValue().get(CATEGORY_TREE_KEY);
            if (json == null) {
                return Optional.empty();
            }
            return Optional.of(mapper.readValue(json, new TypeReference<List<CategoryNode>>() {
            }));
        } catch (Exception e) {
            log.warn("Category cache read failed: {}", e.toString());
            return Optional.empty();
        }
    }

    public void putCategoryTree(List<CategoryNode> tree) {
        try {
            redis.opsForValue().set(CATEGORY_TREE_KEY, mapper.writeValueAsString(tree), withJitter(categoryTtl));
        } catch (Exception e) {
            log.warn("Category cache write failed: {}", e.toString());
        }
    }

    public void evictCategoryTree() {
        try {
            redis.delete(CATEGORY_TREE_KEY);
        } catch (RuntimeException e) {
            log.warn("Category cache evict failed (entry expires by TTL): {}", e.toString());
        }
    }

    private static Duration withJitter(Duration base) {
        long jitterSeconds = ThreadLocalRandom.current().nextLong(0, Math.max(1, base.toSeconds() / 5));
        return base.plusSeconds(jitterSeconds);
    }
}
