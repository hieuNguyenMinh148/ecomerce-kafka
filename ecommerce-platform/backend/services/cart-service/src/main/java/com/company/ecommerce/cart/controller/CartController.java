package com.company.ecommerce.cart.controller;

import com.company.ecommerce.cart.dto.request.AddItemRequest;
import com.company.ecommerce.cart.dto.request.UpdateQuantityRequest;
import com.company.ecommerce.cart.dto.response.CartResponse;
import com.company.ecommerce.cart.service.CartService;
import com.company.ecommerce.common.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Every endpoint works on the cart of the authenticated user; there is no way to address someone else's cart. */
@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartResponse get() {
        return cartService.get(SecurityUtils.requireUserId());
    }

    @PostMapping("/items")
    public CartResponse addItem(@Valid @RequestBody AddItemRequest request) {
        return cartService.addItem(SecurityUtils.requireUserId(), request.productId(), request.quantity());
    }

    @PutMapping("/items/{productId}")
    public CartResponse updateQuantity(@PathVariable UUID productId,
                                       @Valid @RequestBody UpdateQuantityRequest request) {
        return cartService.updateQuantity(SecurityUtils.requireUserId(), productId, request.quantity());
    }

    @DeleteMapping("/items/{productId}")
    public CartResponse removeItem(@PathVariable UUID productId) {
        return cartService.removeItem(SecurityUtils.requireUserId(), productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear() {
        cartService.clear(SecurityUtils.requireUserId());
    }
}
