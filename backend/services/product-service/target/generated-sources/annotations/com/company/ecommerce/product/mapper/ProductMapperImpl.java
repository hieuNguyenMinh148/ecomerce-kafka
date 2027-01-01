package com.company.ecommerce.product.mapper;

import com.company.ecommerce.product.dto.request.ProductRequest;
import com.company.ecommerce.product.dto.response.ProductResponse;
import com.company.ecommerce.product.entity.Product;
import com.company.ecommerce.product.entity.ProductStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-25T11:41:26+0700",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Amazon.com Inc.)"
)
@Component
public class ProductMapperImpl implements ProductMapper {

    @Override
    public ProductResponse toResponse(Product product) {
        if ( product == null ) {
            return null;
        }

        UUID id = null;
        String sku = null;
        String name = null;
        String description = null;
        BigDecimal price = null;
        String currency = null;
        UUID categoryId = null;
        ProductStatus status = null;
        List<String> images = null;
        Instant createdAt = null;
        Instant updatedAt = null;

        id = product.getId();
        sku = product.getSku();
        name = product.getName();
        description = product.getDescription();
        price = product.getPrice();
        currency = product.getCurrency();
        categoryId = product.getCategoryId();
        status = product.getStatus();
        images = copyImages( product.getImages() );
        createdAt = product.getCreatedAt();
        updatedAt = product.getUpdatedAt();

        ProductResponse productResponse = new ProductResponse( id, sku, name, description, price, currency, categoryId, status, images, createdAt, updatedAt );

        return productResponse;
    }

    @Override
    public void apply(ProductRequest request, Product product) {
        if ( request == null ) {
            return;
        }

        if ( request.currency() != null ) {
            product.setCurrency( request.currency() );
        }
        else {
            product.setCurrency( "VND" );
        }
        product.setSku( request.sku() );
        product.setName( request.name() );
        product.setDescription( request.description() );
        product.setPrice( request.price() );
        product.setCategoryId( request.categoryId() );
        if ( product.getImages() != null ) {
            List<String> list = copyImages( request.images() );
            if ( list != null ) {
                product.getImages().clear();
                product.getImages().addAll( list );
            }
            else {
                product.setImages( null );
            }
        }
        else {
            List<String> list = copyImages( request.images() );
            if ( list != null ) {
                product.setImages( list );
            }
        }
    }
}
