package com.example.commerce.service;

import com.example.commerce.dto.AdminProductQuestionResponseDTO;
import com.example.commerce.dto.CreateProductQuestionRequestDTO;
import com.example.commerce.dto.ModerateProductQuestionRequestDTO;
import com.example.commerce.dto.ProductQuestionResponseDTO;
import com.example.commerce.dto.ProductQuestionSubmissionResponseDTO;
import com.example.commerce.entity.ProductQuestion;
import com.example.commerce.entity.ProductQuestionDecision;
import com.example.commerce.entity.ProductQuestionStatus;
import com.example.commerce.entity.User;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductQuestionRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductQuestionService {

    private static final int PUBLIC_PAGE_SIZE = 100;
    private static final int MODERATION_PAGE_SIZE = 100;

    private final ProductRepository productRepository;
    private final ProductQuestionRepository questionRepository;
    private final UserRepository userRepository;

    public ProductQuestionService(
        ProductRepository productRepository,
        ProductQuestionRepository questionRepository,
        UserRepository userRepository
    ) {
        this.productRepository = productRepository;
        this.questionRepository = questionRepository;
        this.userRepository = userRepository;
    }

    public List<ProductQuestionResponseDTO> getPublishedQuestions(Long productId) {
        var product = productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        Long rootId = product.getParentProduct() == null ? productId : product.getParentProduct().getId();
        return questionRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(
                rootId, ProductQuestionStatus.PUBLISHED, PageRequest.of(0, PUBLIC_PAGE_SIZE))
            .getContent().stream()
            .map(this::toPublicResponse)
            .toList();
    }

    @Transactional
    public ProductQuestionSubmissionResponseDTO createQuestion(
        Long productId,
        CreateProductQuestionRequestDTO request,
        Authentication auth
    ) {
        User user = resolveUser(auth);
        var product = productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        ProductQuestion question = new ProductQuestion();
        question.setProduct(product.getParentProduct() == null ? product : product.getParentProduct());
        question.setUser(user);
        question.setQuestionText(request.questionText().trim());
        question.setStatus(ProductQuestionStatus.PENDING);
        ProductQuestion saved = questionRepository.save(question);
        return new ProductQuestionSubmissionResponseDTO(
            saved.getId(), saved.getProduct().getId(), saved.getStatus(), saved.getCreatedAt()
        );
    }

    public List<AdminProductQuestionResponseDTO> getModeratableQuestions(Authentication auth) {
        requireAdmin(auth);
        List<ProductQuestion> questions = new ArrayList<>();
        questions.addAll(questionRepository.findByStatusOrderByCreatedAtAscIdAsc(
            ProductQuestionStatus.PENDING, PageRequest.of(0, MODERATION_PAGE_SIZE)).getContent());
        questions.addAll(questionRepository.findByStatusOrderByCreatedAtAscIdAsc(
            ProductQuestionStatus.PUBLISHED, PageRequest.of(0, MODERATION_PAGE_SIZE)).getContent());
        return questions.stream()
            .sorted(Comparator.comparing(ProductQuestion::getCreatedAt).thenComparing(ProductQuestion::getId))
            .map(this::toAdminResponse)
            .toList();
    }

    @Transactional
    public AdminProductQuestionResponseDTO moderateQuestion(
        Long questionId,
        ModerateProductQuestionRequestDTO request,
        Authentication auth
    ) {
        requireAdmin(auth);
        User admin = resolveUser(auth);
        ProductQuestion question = questionRepository.findByIdForUpdate(questionId)
            .orElseThrow(() -> new ResourceNotFoundException("Product question not found with id: " + questionId));

        if (request.decision() == ProductQuestionDecision.HIDE) {
            if (question.getStatus() == ProductQuestionStatus.HIDDEN) return toAdminResponse(question);
            if (question.getStatus() != ProductQuestionStatus.PENDING
                && question.getStatus() != ProductQuestionStatus.PUBLISHED) {
                throw new InvalidOrderStatusException("Only pending or published questions can be hidden.");
            }
            question.setStatus(ProductQuestionStatus.HIDDEN);
            question.setModeratedBy(admin);
            question.setModeratedAt(Instant.now());
        } else {
            if (question.getStatus() != ProductQuestionStatus.PENDING
                && question.getStatus() != ProductQuestionStatus.PUBLISHED) {
                throw new InvalidOrderStatusException("Only pending or published questions can be answered.");
            }
            if (request.answerText() == null || request.answerText().isBlank()) {
                throw new InvalidOrderStatusException("Enter an answer before publishing.");
            }
            Instant now = Instant.now();
            question.setAnswerText(request.answerText().trim());
            question.setStatus(ProductQuestionStatus.PUBLISHED);
            question.setAnsweredBy(admin);
            question.setAnsweredAt(now);
            question.setModeratedBy(admin);
            question.setModeratedAt(now);
        }
        return toAdminResponse(questionRepository.save(question));
    }

    private User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return userRepository.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }

    private void requireAdmin(Authentication auth) {
        boolean isAdmin = auth != null && auth.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        if (!isAdmin) throw new AccessDeniedException("Only administrators can moderate product questions.");
    }

    private ProductQuestionResponseDTO toPublicResponse(ProductQuestion question) {
        return new ProductQuestionResponseDTO(
            question.getId(),
            question.getProduct().getId(),
            question.getQuestionText(),
            question.getAnswerText(),
            question.getCreatedAt(),
            question.getAnsweredAt()
        );
    }

    private AdminProductQuestionResponseDTO toAdminResponse(ProductQuestion question) {
        return new AdminProductQuestionResponseDTO(
            question.getId(),
            question.getProduct().getId(),
            question.getProduct().getName(),
            question.getQuestionText(),
            question.getAnswerText(),
            question.getStatus(),
            question.getCreatedAt(),
            question.getAnsweredAt(),
            question.getModeratedAt()
        );
    }
}
