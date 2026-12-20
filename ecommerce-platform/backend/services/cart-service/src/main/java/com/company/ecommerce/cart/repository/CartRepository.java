package com.company.ecommerce.cart.repository;

import java.util.Map;
import java.util.UUID;

/** Storage port for carts: product id to quantity, per user. */
public interface CartRepository {

    Map<UUID, Integer> findAll(UUID userId);

    int getQuantity(UUID userId, UUID productId);

    int lineCount(UUID userId);

    void setQuantity(UUID userId, UUID productId, int quantity);

    void remove(UUID userId, UUID productId);

    void clear(UUID userId);
}
