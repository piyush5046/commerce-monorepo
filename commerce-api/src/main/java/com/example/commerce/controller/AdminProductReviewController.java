package com.example.commerce.controller;

import com.example.commerce.dto.AdminProductReviewResponseDTO;
import com.example.commerce.dto.ModerateProductReviewRequestDTO;
import com.example.commerce.service.ProductReviewService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reviews")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminProductReviewController {

    private final ProductReviewService reviewService;

    public AdminProductReviewController(ProductReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/moderation")
    public List<AdminProductReviewResponseDTO> listModeratableReviews(Authentication auth) {
        return reviewService.getModeratableReviews(auth);
    }

    @PatchMapping("/{reviewId}")
    public AdminProductReviewResponseDTO moderateReview(
        @PathVariable Long reviewId,
        @Valid @RequestBody ModerateProductReviewRequestDTO request,
        Authentication auth
    ) {
        return reviewService.moderateReview(reviewId, request, auth);
    }
}
