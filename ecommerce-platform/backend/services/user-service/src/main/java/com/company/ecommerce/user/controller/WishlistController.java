package com.company.ecommerce.user.controller;

import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.user.dto.request.WishlistAddRequest;
import com.company.ecommerce.user.dto.response.WishlistItemResponse;
import com.company.ecommerce.user.service.WishlistService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/users/me/wishlist")
public class WishlistController {

    private final WishlistService wishlistService;

    public WishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    @GetMapping
    public List<WishlistItemResponse> list() {
        return wishlistService.list(SecurityUtils.requireUserId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@Valid @RequestBody WishlistAddRequest request) {
        wishlistService.add(SecurityUtils.requireUserId(), request.productId());
    }

    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID productId) {
        wishlistService.remove(SecurityUtils.requireUserId(), productId);
    }
}
