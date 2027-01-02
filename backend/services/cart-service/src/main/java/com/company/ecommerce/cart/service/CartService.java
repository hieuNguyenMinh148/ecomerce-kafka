package com.company.ecommerce.cart.service;

import com.company.ecommerce.cart.client.ProductClient;
import com.company.ecommerce.cart.client.ProductInfo;
import com.company.ecommerce.cart.dto.response.CartItemResponse;
import com.company.ecommerce.cart.dto.response.CartResponse;
import com.company.ecommerce.cart.repository.CartRepository;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Cart rules. The cart stores only product ids and quantities; names and prices are fetched from product-service
 * every time the cart is read, so a price change is visible immediately and the cart can never show a stale price.
 */
@Service
public class CartService {

    private final CartRepository carts;
    private final ProductClient products;
    private final int maxLines;
    private final int maxQuantity;

    public CartService(CartRepository carts,
                       ProductClient products,
                       @Value("${app.cart.max-lines:50}") int maxLines,
                       @Value("${app.cart.max-quantity:99}") int maxQuantity) {
        this.carts = carts;
        this.products = products;
        this.maxLines = maxLines;
        this.maxQuantity = maxQuantity;
    }

    public CartResponse get(UUID userId) {
        Map<UUID, Integer> stored = carts.findAll(userId);
        if (stored.isEmpty()) {
            return new CartResponse(List.of(), 0, BigDecimal.ZERO, "VND");
        }
        Map<UUID, ProductInfo> info = products.fetchActive(stored.keySet());

        List<CartItemResponse> items = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        String currency = "VND";
        for (Map.Entry<UUID, Integer> line : stored.entrySet()) {
            ProductInfo product = info.get(line.getKey());
            int quantity = line.getValue();
            if (product == null) {
                items.add(new CartItemResponse(line.getKey(), null, null, null,
                        BigDecimal.ZERO, quantity, BigDecimal.ZERO, false));
                continue;
            }
            BigDecimal lineTotal = product.price().multiply(BigDecimal.valueOf(quantity));
            subtotal = subtotal.add(lineTotal);
            currency = product.currency();
            String image = product.images() == null || product.images().isEmpty() ? null : product.images().get(0);
            items.add(new CartItemResponse(product.id(), product.sku(), product.name(), image,
                    product.price(), quantity, lineTotal, true));
        }
        items.sort(Comparator.comparing(CartItemResponse::productId));
        int itemCount = items.stream().mapToInt(CartItemResponse::quantity).sum();
        return new CartResponse(items, itemCount, subtotal, currency);
    }

    public CartResponse addItem(UUID userId, UUID productId, int quantity) {
        if (!products.fetchActive(Set.of(productId)).containsKey(productId)) {
            throw new ResourceNotFoundException("Product", productId);
        }
        int current = carts.getQuantity(userId, productId);
        if (current == 0 && carts.lineCount(userId) >= maxLines) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "The cart cannot hold more than " + maxLines + " different products");
        }
        int updated = current + quantity;
        if (updated > maxQuantity) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "At most " + maxQuantity + " units of one product per cart");
        }
        carts.setQuantity(userId, productId, updated);
        return get(userId);
    }

    public CartResponse updateQuantity(UUID userId, UUID productId, int quantity) {
        if (carts.getQuantity(userId, productId) == 0) {
            throw new ResourceNotFoundException("Cart item", productId);
        }
        if (quantity > maxQuantity) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "At most " + maxQuantity + " units of one product per cart");
        }
        carts.setQuantity(userId, productId, quantity);
        return get(userId);
    }

    public CartResponse removeItem(UUID userId, UUID productId) {
        carts.remove(userId, productId);
        return get(userId);
    }

    public void clear(UUID userId) {
        carts.clear(userId);
    }
}
