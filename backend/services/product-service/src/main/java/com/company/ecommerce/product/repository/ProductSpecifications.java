package com.company.ecommerce.product.repository;

import com.company.ecommerce.common.web.Like;
import com.company.ecommerce.product.entity.Product;
import com.company.ecommerce.product.entity.ProductStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Dynamic, fully parameterized filters (no string concatenation into queries). */
public final class ProductSpecifications {

    private ProductSpecifications() {
    }

    public static Specification<Product> filter(String query,
                                                UUID categoryId,
                                                BigDecimal minPrice,
                                                BigDecimal maxPrice,
                                                ProductStatus status) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                String pattern = Like.contains(query);
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, Like.ESCAPE),
                        cb.like(cb.lower(root.get("sku")), pattern, Like.ESCAPE)));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("categoryId"), categoryId));
            }
            if (minPrice != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("price"), minPrice));
            }
            if (maxPrice != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("price"), maxPrice));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
