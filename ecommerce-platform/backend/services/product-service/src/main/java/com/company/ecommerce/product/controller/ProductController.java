package com.company.ecommerce.product.controller;

import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.product.dto.response.ProductResponse;
import com.company.ecommerce.product.service.ProductCatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Public catalog (no login required). */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductCatalogService catalog;

    public ProductController(ProductCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public PageResponse<ProductResponse> search(@RequestParam(required = false) String q,
                                                @RequestParam(required = false) UUID categoryId,
                                                @RequestParam(required = false) BigDecimal minPrice,
                                                @RequestParam(required = false) BigDecimal maxPrice,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size,
                                                @RequestParam(required = false) String sort) {
        return catalog.search(q, categoryId, minPrice, maxPrice, page, size, sort);
    }

    /** Used by cart-service and order-service. Unknown or inactive ids are simply absent from the result. */
    @GetMapping("/batch")
    public List<ProductResponse> batch(@RequestParam Set<UUID> ids) {
        return catalog.batch(ids);
    }

    @GetMapping("/{id}")
    public ProductResponse get(@PathVariable UUID id) {
        return catalog.get(id);
    }
}
