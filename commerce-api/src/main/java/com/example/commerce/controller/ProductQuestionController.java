package com.example.commerce.controller;

import com.example.commerce.dto.CreateProductQuestionRequestDTO;
import com.example.commerce.dto.ProductQuestionResponseDTO;
import com.example.commerce.dto.ProductQuestionSubmissionResponseDTO;
import com.example.commerce.service.ProductQuestionService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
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
@RequestMapping("/api/products/{productId}/questions")
@CrossOrigin(origins = "http://localhost:4200")
public class ProductQuestionController {

    private final ProductQuestionService questionService;

    public ProductQuestionController(ProductQuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping
    public List<ProductQuestionResponseDTO> listQuestions(@PathVariable Long productId) {
        return questionService.getPublishedQuestions(productId);
    }

    @PostMapping
    public ResponseEntity<ProductQuestionSubmissionResponseDTO> createQuestion(
        @PathVariable Long productId,
        @Valid @RequestBody CreateProductQuestionRequestDTO request,
        Authentication auth
    ) {
        ProductQuestionSubmissionResponseDTO created = questionService.createQuestion(productId, request, auth);
        return ResponseEntity.created(URI.create("/api/products/" + productId + "/questions/" + created.id()))
            .body(created);
    }
}
