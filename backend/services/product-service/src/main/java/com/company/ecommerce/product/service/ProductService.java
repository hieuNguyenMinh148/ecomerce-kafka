package com.company.ecommerce.product.service;

import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.exception.ConflictException;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.product.cache.CatalogCache;
import com.company.ecommerce.product.dto.request.ProductRequest;
import com.company.ecommerce.product.dto.response.ProductResponse;
import com.company.ecommerce.product.entity.Product;
import com.company.ecommerce.product.entity.ProductStatus;
import com.company.ecommerce.product.event.ProductEventPublisher;
import com.company.ecommerce.product.mapper.ProductMapper;
import com.company.ecommerce.product.repository.CategoryRepository;
import com.company.ecommerce.product.repository.ProductRepository;
import com.company.ecommerce.product.repository.ProductSpecifications;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Catalog commands and database reads. Public cached reads live in {@link ProductCatalogService}. */
@Service
public class ProductService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "price", "name");

    private final ProductRepository products;
    private final CategoryRepository categories;
    private final ProductMapper mapper;
    private final ProductEventPublisher events;
    private final CatalogCache cache;

    public ProductService(ProductRepository products,
                          CategoryRepository categories,
                          ProductMapper mapper,
                          ProductEventPublisher events,
                          CatalogCache cache) {
        this.products = products;
        this.categories = categories;
        this.mapper = mapper;
        this.events = events;
        this.cache = cache;
    }

    @Transactional
    public ProductResponse create(ProductRequest request) {
        if (products.existsBySku(request.sku())) {
            throw new ConflictException("SKU already exists: " + request.sku());
        }
        requireCategory(request);

        Product product = new Product();
        mapper.apply(request, product);
        product.setStatus(request.status() != null ? request.status() : ProductStatus.DRAFT);
        try {
            products.saveAndFlush(product);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("SKU already exists: " + request.sku());
        }
        events.publish(EventTypes.PRODUCT_CREATED, product);
        return mapper.toResponse(product);
    }

    @Transactional
    public ProductResponse update(UUID id, ProductRequest request) {
        Product product = find(id);
        if (!product.getSku().equals(request.sku()) && products.existsBySku(request.sku())) {
            throw new ConflictException("SKU already exists: " + request.sku());
        }
        requireCategory(request);

        BigDecimal oldPrice = product.getPrice();
        mapper.apply(request, product);
        if (request.status() != null) {
            product.setStatus(request.status());
        }
        products.saveAndFlush(product);

        events.publish(EventTypes.PRODUCT_UPDATED, product);
        if (oldPrice.compareTo(product.getPrice()) != 0) {
            events.publishPriceChanged(product, oldPrice);
        }
        AfterCommit.run(() -> cache.evictProduct(id));
        return mapper.toResponse(product);
    }

    @Transactional
    public ProductResponse updateStatus(UUID id, ProductStatus status) {
        Product product = find(id);
        product.setStatus(status);
        products.saveAndFlush(product);
        events.publish(EventTypes.PRODUCT_UPDATED, product);
        AfterCommit.run(() -> cache.evictProduct(id));
        return mapper.toResponse(product);
    }

    /** Soft delete: the row stays for order history but disappears from every query. */
    @Transactional
    public void delete(UUID id) {
        Product product = find(id);
        product.setDeleted(true);
        product.setStatus(ProductStatus.INACTIVE);
        products.saveAndFlush(product);
        events.publish(EventTypes.PRODUCT_DELETED, product);
        AfterCommit.run(() -> cache.evictProduct(id));
    }

    @Transactional(readOnly = true)
    public ProductResponse get(UUID id) {
        return mapper.toResponse(find(id));
    }

    @Transactional(readOnly = true)
    public ProductResponse getActive(UUID id) {
        Product product = find(id);
        if (product.getStatus() != ProductStatus.ACTIVE) {
            throw new ResourceNotFoundException("Product", id);
        }
        return mapper.toResponse(product);
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> search(String query, UUID categoryId, BigDecimal minPrice,
                                                BigDecimal maxPrice, ProductStatus status,
                                                int page, int size, String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt");
        return PageResponse.of(products
                .findAll(ProductSpecifications.filter(query, categoryId, minPrice, maxPrice, status), pageable)
                .map(mapper::toResponse));
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> findActiveByIds(Collection<UUID> ids) {
        return products.findByIdInAndStatus(ids, ProductStatus.ACTIVE).stream().map(mapper::toResponse).toList();
    }

    private Product find(UUID id) {
        return products.findById(id).orElseThrow(() -> new ResourceNotFoundException("Product", id));
    }

    private void requireCategory(ProductRequest request) {
        if (request.categoryId() != null && !categories.existsById(request.categoryId())) {
            throw new ResourceNotFoundException("Category", request.categoryId());
        }
    }
}
