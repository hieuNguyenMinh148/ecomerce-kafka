package com.company.ecommerce.product.repository;

import com.company.ecommerce.product.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    boolean existsBySlug(String slug);

    boolean existsByParentId(UUID parentId);

    List<Category> findByActiveTrueOrderBySortOrderAscNameAsc();
}
