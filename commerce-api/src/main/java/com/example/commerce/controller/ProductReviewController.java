package com.example.commerce.controller;

import com.example.commerce.dto.CreateProductReviewRequestDTO;
import com.example.commerce.dto.ProductReviewResponseDTO;
import com.example.commerce.dto.ProductReviewsResponseDTO;
import com.example.commerce.service.ProductReviewService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products/{productId}/reviews")
@CrossOrigin(origins = "http://localhost:4200")
public class ProductReviewController {

    private final ProductReviewService reviewService;

    public ProductReviewController(ProductReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping
    public ProductReviewsResponseDTO listReviews(@PathVariable Long productId) {
        return reviewService.getApprovedReviews(productId);
    }

    @PostMapping
    public ResponseEntity<ProductReviewResponseDTO> createReview(
        @PathVariable Long productId,
        @Valid @RequestBody CreateProductReviewRequestDTO request,
        Authentication auth
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(reviewService.createReview(productId, request, auth));
    }
}
