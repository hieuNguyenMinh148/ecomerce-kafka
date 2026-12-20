package com.company.ecommerce.product.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.product.cache.CatalogCache;
import com.company.ecommerce.product.cache.RedisLock;
import com.company.ecommerce.product.dto.response.ProductResponse;
import com.company.ecommerce.product.entity.ProductStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Public, cache-aside reads for shoppers. Only ACTIVE products are ever visible or cached. */
@Service
public class ProductCatalogService {

    private static final int MAX_BATCH = 100;

    private final ProductService productService;
    private final CatalogCache cache;
    private final RedisLock lock;

    public ProductCatalogService(ProductService productService, CatalogCache cache, RedisLock lock) {
        this.productService = productService;
        this.cache = cache;
        this.lock = lock;
    }

    /**
     * Cache-aside with single-flight refill: on a miss one request takes a short lock and reloads from the
     * database; concurrent requests wait briefly and then re-check the cache before falling back to the database.
     */
    public ProductResponse get(UUID id) {
        Optional<ProductResponse> cached = cache.getProduct(id);
        if (cached.isPresent()) {
            return cached.get();
        }

        String lockKey = "lock:product:" + id;
        String token = lock.tryLock(lockKey, Duration.ofSeconds(5));
        try {
            if (token == null) {
                pause(50);
                cached = cache.getProduct(id);
                if (cached.isPresent()) {
                    return cached.get();
                }
            }
            ProductResponse loaded = productService.getActive(id);
            cache.putProduct(loaded);
            return loaded;
        } finally {
            if (token != null) {
                lock.unlock(lockKey, token);
            }
        }
    }

    public PageResponse<ProductResponse> search(String query, UUID categoryId, BigDecimal minPrice,
                                                BigDecimal maxPrice, int page, int size, String sort) {
        return productService.search(query, categoryId, minPrice, maxPrice, ProductStatus.ACTIVE, page, size, sort);
    }

    /** Active products only: a missing id means "not available". */
    public List<ProductResponse> batch(Set<UUID> ids) {
        if (ids.size() > MAX_BATCH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "At most " + MAX_BATCH + " ids per request");
        }
        return productService.findActiveByIds(ids);
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
