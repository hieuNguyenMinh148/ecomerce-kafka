package com.company.ecommerce.product.mapper;

import com.company.ecommerce.product.dto.request.ProductRequest;
import com.company.ecommerce.product.dto.response.ProductResponse;
import com.company.ecommerce.product.entity.Product;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.ArrayList;
import java.util.List;

@Mapper(componentModel = "spring")
public interface ProductMapper {

    ProductResponse toResponse(Product product);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "currency", source = "currency", defaultValue = "VND")
    void apply(ProductRequest request, @MappingTarget Product product);

    default List<String> copyImages(List<String> images) {
        return images == null ? new ArrayList<>() : new ArrayList<>(images);
    }
}
