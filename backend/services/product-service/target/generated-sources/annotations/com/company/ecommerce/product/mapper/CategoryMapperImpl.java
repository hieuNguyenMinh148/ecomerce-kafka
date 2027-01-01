package com.company.ecommerce.product.mapper;

import com.company.ecommerce.product.dto.request.CategoryRequest;
import com.company.ecommerce.product.dto.response.CategoryResponse;
import com.company.ecommerce.product.entity.Category;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-25T11:41:25+0700",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Amazon.com Inc.)"
)
@Component
public class CategoryMapperImpl implements CategoryMapper {

    @Override
    public CategoryResponse toResponse(Category category) {
        if ( category == null ) {
            return null;
        }

        UUID id = null;
        String name = null;
        String slug = null;
        UUID parentId = null;
        int sortOrder = 0;
        boolean active = false;

        id = category.getId();
        name = category.getName();
        slug = category.getSlug();
        parentId = category.getParentId();
        sortOrder = category.getSortOrder();
        active = category.isActive();

        CategoryResponse categoryResponse = new CategoryResponse( id, name, slug, parentId, sortOrder, active );

        return categoryResponse;
    }

    @Override
    public void apply(CategoryRequest request, Category category) {
        if ( request == null ) {
            return;
        }

        category.setName( request.name() );
        category.setSlug( request.slug() );
        category.setParentId( request.parentId() );
        category.setSortOrder( request.sortOrder() );
        category.setActive( request.active() );
    }
}
