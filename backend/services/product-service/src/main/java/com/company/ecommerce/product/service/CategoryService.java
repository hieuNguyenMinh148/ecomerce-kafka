package com.company.ecommerce.product.service;

import com.company.ecommerce.common.exception.ConflictException;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.product.cache.CatalogCache;
import com.company.ecommerce.product.dto.request.CategoryRequest;
import com.company.ecommerce.product.dto.response.CategoryNode;
import com.company.ecommerce.product.dto.response.CategoryResponse;
import com.company.ecommerce.product.entity.Category;
import com.company.ecommerce.product.mapper.CategoryMapper;
import com.company.ecommerce.product.repository.CategoryRepository;
import com.company.ecommerce.product.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class CategoryService {

    private final CategoryRepository categories;
    private final ProductRepository products;
    private final CategoryMapper mapper;
    private final CatalogCache cache;

    public CategoryService(CategoryRepository categories,
                           ProductRepository products,
                           CategoryMapper mapper,
                           CatalogCache cache) {
        this.categories = categories;
        this.products = products;
        this.mapper = mapper;
        this.cache = cache;
    }

    /** Cached category tree of active categories. */
    public List<CategoryNode> tree() {
        Optional<List<CategoryNode>> cached = cache.getCategoryTree();
        if (cached.isPresent()) {
            return cached.get();
        }
        List<CategoryNode> tree = loadTree();
        cache.putCategoryTree(tree);
        return tree;
    }

    @Transactional(readOnly = true)
    public List<CategoryNode> loadTree() {
        List<Category> all = categories.findByActiveTrueOrderBySortOrderAscNameAsc();
        Map<UUID, List<Category>> byParent = new HashMap<>();
        List<Category> roots = new ArrayList<>();
        for (Category category : all) {
            if (category.getParentId() == null) {
                roots.add(category);
            } else {
                byParent.computeIfAbsent(category.getParentId(), k -> new ArrayList<>()).add(category);
            }
        }
        return roots.stream().map(root -> toNode(root, byParent)).toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listAll() {
        return categories.findAll().stream()
                .sorted(Comparator.comparingInt(Category::getSortOrder).thenComparing(Category::getName))
                .map(mapper::toResponse).toList();
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        if (categories.existsBySlug(request.slug())) {
            throw new ConflictException("Slug already exists: " + request.slug());
        }
        requireParent(request.parentId());
        Category category = new Category();
        mapper.apply(request, category);
        categories.saveAndFlush(category);
        AfterCommit.run(cache::evictCategoryTree);
        return mapper.toResponse(category);
    }

    @Transactional
    public CategoryResponse update(UUID id, CategoryRequest request) {
        Category category = find(id);
        if (!category.getSlug().equals(request.slug()) && categories.existsBySlug(request.slug())) {
            throw new ConflictException("Slug already exists: " + request.slug());
        }
        if (request.parentId() != null && request.parentId().equals(id)) {
            throw new ConflictException("A category cannot be its own parent");
        }
        requireParent(request.parentId());
        mapper.apply(request, category);
        categories.saveAndFlush(category);
        AfterCommit.run(cache::evictCategoryTree);
        return mapper.toResponse(category);
    }

    @Transactional
    public void delete(UUID id) {
        Category category = find(id);
        if (categories.existsByParentId(id)) {
            throw new ConflictException("Category has child categories");
        }
        if (products.existsByCategoryId(id)) {
            throw new ConflictException("Category still has products");
        }
        categories.delete(category);
        AfterCommit.run(cache::evictCategoryTree);
    }

    private CategoryNode toNode(Category category, Map<UUID, List<Category>> byParent) {
        List<CategoryNode> children = byParent.getOrDefault(category.getId(), List.of()).stream()
                .map(child -> toNode(child, byParent)).toList();
        return new CategoryNode(category.getId(), category.getName(), category.getSlug(),
                category.getSortOrder(), children);
    }

    private Category find(UUID id) {
        return categories.findById(id).orElseThrow(() -> new ResourceNotFoundException("Category", id));
    }

    private void requireParent(UUID parentId) {
        if (parentId != null && !categories.existsById(parentId)) {
            throw new ResourceNotFoundException("Category", parentId);
        }
    }
}
