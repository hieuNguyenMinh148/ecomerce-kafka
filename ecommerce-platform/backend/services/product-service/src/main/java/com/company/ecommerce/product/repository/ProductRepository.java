package com.company.ecommerce.product.repository;

import com.company.ecommerce.product.entity.Product;
import com.company.ecommerce.product.entity.ProductStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {

    boolean existsBySku(String sku);

    boolean existsByCategoryId(UUID categoryId);

    List<Product> findByIdInAndStatus(Collection<UUID> ids, ProductStatus status);
}
