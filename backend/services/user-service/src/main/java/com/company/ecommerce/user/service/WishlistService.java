package com.company.ecommerce.user.service;

import com.company.ecommerce.user.dto.response.WishlistItemResponse;
import com.company.ecommerce.user.entity.WishlistItem;
import com.company.ecommerce.user.repository.WishlistRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class WishlistService {

    private final WishlistRepository wishlist;

    public WishlistService(WishlistRepository wishlist) {
        this.wishlist = wishlist;
    }

    @Transactional(readOnly = true)
    public List<WishlistItemResponse> list(UUID userId) {
        return wishlist.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(item -> new WishlistItemResponse(item.getProductId(), item.getCreatedAt()))
                .toList();
    }

    /** Idempotent: adding the same product twice is not an error. */
    @Transactional
    public void add(UUID userId, UUID productId) {
        if (wishlist.existsByUserIdAndProductId(userId, productId)) {
            return;
        }
        WishlistItem item = new WishlistItem();
        item.setUserId(userId);
        item.setProductId(productId);
        wishlist.save(item);
    }

    @Transactional
    public void remove(UUID userId, UUID productId) {
        wishlist.findByUserIdAndProductId(userId, productId).ifPresent(wishlist::delete);
    }
}
