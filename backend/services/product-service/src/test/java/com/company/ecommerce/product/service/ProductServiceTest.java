package com.company.ecommerce.product.service;

import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.exception.ConflictException;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.product.cache.CatalogCache;
import com.company.ecommerce.product.dto.request.ProductRequest;
import com.company.ecommerce.product.entity.Product;
import com.company.ecommerce.product.entity.ProductStatus;
import com.company.ecommerce.product.event.ProductEventPublisher;
import com.company.ecommerce.product.mapper.ProductMapper;
import com.company.ecommerce.product.repository.CategoryRepository;
import com.company.ecommerce.product.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock ProductRepository products;
    @Mock CategoryRepository categories;
    @Mock ProductMapper mapper;
    @Mock ProductEventPublisher events;
    @Mock CatalogCache cache;

    private ProductService service;

    @BeforeEach
    void setUp() {
        service = new ProductService(products, categories, mapper, events, cache);
    }

    private ProductRequest request(String sku, String price) {
        return new ProductRequest(sku, "Name", "desc", new BigDecimal(price), "VND", null,
                ProductStatus.ACTIVE, List.of());
    }

    private Product existing(UUID id, String sku, String price) {
        Product product = new Product();
        product.setId(id);
        product.setSku(sku);
        product.setName("Name");
        product.setPrice(new BigDecimal(price));
        product.setStatus(ProductStatus.ACTIVE);
        return product;
    }

    @Test
    void createRejectsDuplicateSku() {
        when(products.existsBySku("SKU-1")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("SKU-1", "100")))
                .isInstanceOf(ConflictException.class);
        verify(products, never()).saveAndFlush(any());
        verify(events, never()).publish(any(), any());
    }

    @Test
    void createPublishesProductCreatedEvent() {
        when(products.existsBySku("SKU-1")).thenReturn(false);

        service.create(request("SKU-1", "100"));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(products).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(ProductStatus.ACTIVE);
        verify(events).publish(eq(EventTypes.PRODUCT_CREATED), any(Product.class));
    }

    @Test
    void createWithoutStatusStartsAsDraft() {
        service.create(new ProductRequest("SKU-2", "Name", "desc", new BigDecimal("100"), "VND", null,
                null, List.of()));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(products).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(ProductStatus.DRAFT);
    }

    @Test
    void priceChangePublishesPriceChangedAndEvictsCache() {
        UUID id = UUID.randomUUID();
        Product product = existing(id, "SKU-1", "100.00");
        when(products.findById(id)).thenReturn(Optional.of(product));
        // The mapper is a mock, so simulate what apply() does to the price.
        org.mockito.Mockito.doAnswer(invocation -> {
            product.setPrice(new BigDecimal("150.00"));
            return null;
        }).when(mapper).apply(any(ProductRequest.class), any(Product.class));

        service.update(id, request("SKU-1", "150.00"));

        verify(events).publish(eq(EventTypes.PRODUCT_UPDATED), eq(product));
        verify(events).publishPriceChanged(product, new BigDecimal("100.00"));
        verify(cache).evictProduct(id);
    }

    @Test
    void unchangedPriceDoesNotPublishPriceChanged() {
        UUID id = UUID.randomUUID();
        Product product = existing(id, "SKU-1", "100.00");
        when(products.findById(id)).thenReturn(Optional.of(product));

        service.update(id, request("SKU-1", "100.00"));

        verify(events, never()).publishPriceChanged(any(), any());
    }

    @Test
    void deleteIsSoftAndPublishesProductDeleted() {
        UUID id = UUID.randomUUID();
        Product product = existing(id, "SKU-1", "100.00");
        when(products.findById(id)).thenReturn(Optional.of(product));

        service.delete(id);

        assertThat(product.isDeleted()).isTrue();
        assertThat(product.getStatus()).isEqualTo(ProductStatus.INACTIVE);
        verify(events).publish(eq(EventTypes.PRODUCT_DELETED), eq(product));
        verify(products, never()).delete(any(Product.class));
        verify(cache).evictProduct(id);
    }

    @Test
    void inactiveProductIsNotFoundForShoppers() {
        UUID id = UUID.randomUUID();
        Product product = existing(id, "SKU-1", "100.00");
        product.setStatus(ProductStatus.DRAFT);
        when(products.findById(id)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> service.getActive(id)).isInstanceOf(ResourceNotFoundException.class);
    }
}
