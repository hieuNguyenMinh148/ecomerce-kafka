package com.company.ecommerce.cart.service;

import com.company.ecommerce.cart.client.ProductClient;
import com.company.ecommerce.cart.client.ProductInfo;
import com.company.ecommerce.cart.dto.response.CartResponse;
import com.company.ecommerce.cart.repository.CartRepository;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock CartRepository carts;
    @Mock ProductClient products;

    private CartService service;
    private final UUID userId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new CartService(carts, products, 3, 10);
    }

    private ProductInfo product(UUID id, String price) {
        return new ProductInfo(id, "SKU", "Shirt", new BigDecimal(price), "VND", List.of("http://img/1.png"));
    }

    @Test
    void totalsUseCurrentProductPrices() {
        UUID other = UUID.randomUUID();
        when(carts.findAll(userId)).thenReturn(Map.of(productId, 2, other, 1));
        when(products.fetchActive(Set.of(productId, other))).thenReturn(Map.of(
                productId, product(productId, "100000"),
                other, product(other, "50000")));

        CartResponse cart = service.get(userId);

        assertThat(cart.subtotal()).isEqualByComparingTo("250000");
        assertThat(cart.itemCount()).isEqualTo(3);
        assertThat(cart.items()).allMatch(item -> item.available());
    }

    @Test
    void removedProductsAreFlaggedAndExcludedFromTotal() {
        when(carts.findAll(userId)).thenReturn(Map.of(productId, 2));
        when(products.fetchActive(Set.of(productId))).thenReturn(Map.of());

        CartResponse cart = service.get(userId);

        assertThat(cart.items()).hasSize(1);
        assertThat(cart.items().get(0).available()).isFalse();
        assertThat(cart.subtotal()).isEqualByComparingTo("0");
    }

    @Test
    void addingAnUnknownProductIsRejected() {
        when(products.fetchActive(Set.of(productId))).thenReturn(Map.of());

        assertThatThrownBy(() -> service.addItem(userId, productId, 1))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(carts, never()).setQuantity(userId, productId, 1);
    }

    @Test
    void addingAccumulatesQuantity() {
        when(products.fetchActive(Set.of(productId))).thenReturn(Map.of(productId, product(productId, "10")));
        when(carts.getQuantity(userId, productId)).thenReturn(2);
        when(carts.findAll(userId)).thenReturn(Map.of(productId, 5));

        service.addItem(userId, productId, 3);

        verify(carts).setQuantity(userId, productId, 5);
    }

    @Test
    void quantityCapIsEnforced() {
        when(products.fetchActive(Set.of(productId))).thenReturn(Map.of(productId, product(productId, "10")));
        when(carts.getQuantity(userId, productId)).thenReturn(9);

        assertThatThrownBy(() -> service.addItem(userId, productId, 2)).isInstanceOf(BusinessException.class);
        verify(carts, never()).setQuantity(userId, productId, 11);
    }

    @Test
    void lineCapIsEnforcedForNewProductsOnly() {
        when(products.fetchActive(Set.of(productId))).thenReturn(Map.of(productId, product(productId, "10")));
        when(carts.getQuantity(userId, productId)).thenReturn(0);
        when(carts.lineCount(userId)).thenReturn(3);

        assertThatThrownBy(() -> service.addItem(userId, productId, 1)).isInstanceOf(BusinessException.class);
        verify(carts, never()).setQuantity(any(), any(), anyInt());
    }

    @Test
    void updatingAMissingLineIsNotFound() {
        when(carts.getQuantity(userId, productId)).thenReturn(0);

        assertThatThrownBy(() -> service.updateQuantity(userId, productId, 2))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
