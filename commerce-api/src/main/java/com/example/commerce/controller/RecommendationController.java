package com.example.commerce.controller;

import com.example.commerce.service.RecommendationService;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recommendations")
@CrossOrigin(origins = "http://localhost:4200")
public class RecommendationController {
    private final RecommendationService recommendations;

    public RecommendationController(RecommendationService recommendations) {
        this.recommendations = recommendations;
    }

    @GetMapping
    public ResponseEntity<RecommendationService.Recommendations> personalized(Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(recommendations.personalized(auth));
    }

    @GetMapping("/together")
    public ResponseEntity<RecommendationService.Recommendations> together(
        Authentication auth, @RequestParam("productId") List<Long> productIds
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(recommendations.together(auth, productIds));
    }
}
