package com.company.ecommerce.product.controller;

import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.product.dto.request.ReviewRequest;
import com.company.ecommerce.product.dto.response.ReviewResponse;
import com.company.ecommerce.product.dto.response.ReviewSummaryResponse;
import com.company.ecommerce.product.repository.ReviewRepository;
import com.company.ecommerce.product.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Reading is public. Writing needs a login; "mine" paths need it even for GET. */
@RestController
@RequestMapping("/api/products/{productId}/reviews")
public class ReviewController {

    private final ReviewRepository reviews;
    private final ProductService products;

    public ReviewController(ReviewRepository reviews, ProductService products) {
        this.reviews = reviews;
        this.products = products;
    }

    @GetMapping
    public PageResponse<ReviewResponse> list(@PathVariable UUID productId,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        products.getActive(productId);
        return reviews.findVisible(productId, page, size);
    }

    @GetMapping("/summary")
    public ReviewSummaryResponse summary(@PathVariable UUID productId) {
        products.getActive(productId);
        return reviews.summary(productId);
    }

    @GetMapping("/mine")
    @PreAuthorize("isAuthenticated()")
    public ReviewResponse mine(@PathVariable UUID productId) {
        return reviews.findByUser(productId, SecurityUtils.requireUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Review of product", productId));
    }

    @PutMapping("/mine")
    @PreAuthorize("isAuthenticated()")
    public ReviewResponse save(@PathVariable UUID productId, @Valid @RequestBody ReviewRequest request) {
        products.getActive(productId);
        String comment = request.comment() == null || request.comment().isBlank() ? null : request.comment().strip();
        return reviews.save(productId, SecurityUtils.requireUserId(), request.rating(), comment);
    }

    @DeleteMapping("/mine")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID productId) {
        if (!reviews.delete(productId, SecurityUtils.requireUserId())) {
            throw new ResourceNotFoundException("Review of product", productId);
        }
    }
}
