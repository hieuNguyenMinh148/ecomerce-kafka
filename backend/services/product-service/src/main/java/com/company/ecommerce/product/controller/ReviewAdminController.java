package com.company.ecommerce.product.controller;

import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.product.dto.request.ReviewVisibilityRequest;
import com.company.ecommerce.product.dto.response.AdminReviewResponse;
import com.company.ecommerce.product.repository.ReviewRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Moderation. Lives under /api/admin/products so the gateway routes it here. */
@RestController
@RequestMapping("/api/admin/products/reviews")
@PreAuthorize(Authz.PRODUCT_WRITE)
public class ReviewAdminController {

    private final ReviewRepository reviews;

    public ReviewAdminController(ReviewRepository reviews) {
        this.reviews = reviews;
    }

    @GetMapping
    public PageResponse<AdminReviewResponse> list(@RequestParam(required = false) UUID productId,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return reviews.findAll(productId, page, size);
    }

    @PatchMapping("/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setHidden(@PathVariable UUID reviewId, @Valid @RequestBody ReviewVisibilityRequest request) {
        if (!reviews.setHidden(reviewId, request.hidden())) {
            throw new ResourceNotFoundException("Review", reviewId);
        }
    }
}
