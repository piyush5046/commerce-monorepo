package com.example.commerce.controller;

import com.example.commerce.dto.AdminProductQuestionResponseDTO;
import com.example.commerce.dto.ModerateProductQuestionRequestDTO;
import com.example.commerce.service.ProductQuestionService;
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
@RequestMapping("/api/questions")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminProductQuestionController {

    private final ProductQuestionService questionService;

    public AdminProductQuestionController(ProductQuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping("/moderation")
    public List<AdminProductQuestionResponseDTO> listModeratableQuestions(Authentication auth) {
        return questionService.getModeratableQuestions(auth);
    }

    @PatchMapping("/{questionId}")
    public AdminProductQuestionResponseDTO moderateQuestion(
        @PathVariable Long questionId,
        @Valid @RequestBody ModerateProductQuestionRequestDTO request,
        Authentication auth
    ) {
        return questionService.moderateQuestion(questionId, request, auth);
    }
}
