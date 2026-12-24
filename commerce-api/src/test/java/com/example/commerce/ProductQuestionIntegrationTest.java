package com.example.commerce;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:product_questions_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class ProductQuestionIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired ProductRepository productRepository;
    @Autowired UserRepository userRepository;
    @Autowired JwtService jwtService;
    @Autowired ProductService productService;

    @Test
    void questionsRequireSignInAndStayPrivateUntilAdminPublishesAnAnswer() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product root = createProduct();
        var variant = productService.createVariant(root.getId(),
            new ProductVariantRequestDTO("QA-VARIANT-" + UUID.randomUUID(), "M", "Blue",
                new BigDecimal("14.00"), 2));
        String customerToken = bearer(customer.token());

        mockMvc.perform(get("/api/products/{id}/questions", root.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(post("/api/products/{id}/questions", root.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(questionPayload("Will this chair fit a standard desk?")))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/products/{id}/questions", root.getId())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(questionPayload("   ")))
            .andExpect(status().isBadRequest());

        MvcResult submitted = mockMvc.perform(post("/api/products/{id}/questions", variant.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(questionPayload("Will this chair fit a standard desk?")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.productId").value(root.getId()))
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andReturn();
        long questionId = objectMapper.readTree(submitted.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/products/{id}/questions", root.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/questions/moderation")
                .header("Authorization", customerToken))
            .andExpect(status().isForbidden());

        String adminToken = createAdminToken();
        mockMvc.perform(get("/api/questions/moderation")
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].questionText").value("Will this chair fit a standard desk?"))
            .andExpect(jsonPath("$[0].status").value("PENDING"));

        mockMvc.perform(patch("/api/questions/{id}", questionId)
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"ANSWER","answerText":"Yes, it fits most standard desks."}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/questions/{id}", questionId)
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"ANSWER","answerText":"Yes, it fits most standard desks."}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PUBLISHED"))
            .andExpect(jsonPath("$.answeredAt").isNotEmpty());

        mockMvc.perform(get("/api/products/{id}/questions", root.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].questionText").value("Will this chair fit a standard desk?"))
            .andExpect(jsonPath("$[0].answerText").value("Yes, it fits most standard desks."))
            .andExpect(jsonPath("$[0].user").doesNotExist());
        mockMvc.perform(get("/api/products/{id}/questions", variant.id()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(patch("/api/questions/{id}", questionId)
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"HIDE"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("HIDDEN"));

        mockMvc.perform(get("/api/products/{id}/questions", root.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());
    }

    private AuthResponseDTO registerUser() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "question-" + UUID.randomUUID() + "@example.com",
            "Password123!"
        );
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
    }

    private Product createProduct() {
        Product product = new Product();
        product.setSku("QA-" + UUID.randomUUID());
        product.setName("Question item");
        product.setPrice(new BigDecimal("12.50"));
        product.setStockQuantity(4);
        return productRepository.saveAndFlush(product);
    }

    private String createAdminToken() {
        User admin = new User();
        admin.setEmail("question-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("test-password-hash");
        admin.setRole(Role.ADMIN);
        return jwtService.generateToken(userRepository.saveAndFlush(admin));
    }

    private String questionPayload(String questionText) throws Exception {
        return objectMapper.writeValueAsString(java.util.Map.of("questionText", questionText));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
