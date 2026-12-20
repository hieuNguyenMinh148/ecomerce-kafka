package com.company.ecommerce.product.mapper;

import com.company.ecommerce.product.dto.request.CategoryRequest;
import com.company.ecommerce.product.dto.response.CategoryResponse;
import com.company.ecommerce.product.entity.Category;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface CategoryMapper {

    CategoryResponse toResponse(Category category);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void apply(CategoryRequest request, @MappingTarget Category category);
}
