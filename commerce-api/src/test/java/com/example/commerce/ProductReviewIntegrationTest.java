package com.example.commerce;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.util.List;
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
    "app.payment.provider=mock",
    "spring.datasource.url=jdbc:h2:mem:reviews_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class ProductReviewIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired ProductRepository productRepository;
    @Autowired UserRepository userRepository;
    @Autowired JwtService jwtService;
    @Autowired ProductService productService;

    @Test
    void shouldRequireDeliveredOwnershipAndAdminApprovalBeforePublishingReview() throws Exception {
        AuthResponseDTO customer = registerUser();
        AuthResponseDTO anotherCustomer = registerUser();
        Product product = createProduct();
        OrderResponseDTO order = createOrder(customer, product.getId());
        long orderItemId = order.items().getFirst().id();

        mockMvc.perform(post("/api/products/{id}/reviews", product.getId())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reviewPayload(orderItemId, 5, "Excellent quality.")))
            .andExpect(status().isConflict());

        mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"paymentMethod":"MOCK_SUCCESS"}
                    """))
            .andExpect(status().isOk());

        String adminToken = createAdminToken();
        markDelivered(order.id(), adminToken);

        mockMvc.perform(post("/api/products/{id}/reviews", product.getId())
                .header("Authorization", bearer(anotherCustomer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reviewPayload(orderItemId, 5, "Not my purchase.")))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/products/{id}/reviews", product.getId())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reviewPayload(orderItemId, 0, "Invalid rating.")))
            .andExpect(status().isBadRequest());

        MvcResult reviewResult = mockMvc.perform(post("/api/products/{id}/reviews", product.getId())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reviewPayload(orderItemId, 5, "Excellent quality.")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.verifiedPurchase").value(true))
            .andReturn();
        long reviewId = objectMapper.readTree(reviewResult.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/products/{id}/reviews", product.getId())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reviewPayload(orderItemId, 4, "Duplicate review.")))
            .andExpect(status().isConflict());

        mockMvc.perform(get("/api/products/{id}/reviews", product.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalReviews").value(0))
            .andExpect(jsonPath("$.reviews").isEmpty());

        mockMvc.perform(get("/api/reviews/moderation").header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].productName").value(product.getName()))
            .andExpect(jsonPath("$[0].orderNumber").value(order.orderNumber()));

        mockMvc.perform(patch("/api/reviews/{id}", reviewId)
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE"}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/reviews/{id}", reviewId)
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPROVED"));

        mockMvc.perform(get("/api/products/{id}/reviews", product.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalReviews").value(1))
            .andExpect(jsonPath("$.reviews[0].rating").value(5))
            .andExpect(jsonPath("$.reviews[0].verifiedPurchase").value(true));

        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageRating").value(5.0))
                .andExpect(jsonPath("$.reviewCount").value(1));

        mockMvc.perform(get("/api/products/search").param("q", product.getSku()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.products[0].averageRating").value(5.0))
            .andExpect(jsonPath("$.products[0].reviewCount").value(1));

        mockMvc.perform(get("/api/orders/{id}", order.id())
                .header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].reviewSubmitted").value(true));

        mockMvc.perform(patch("/api/reviews/{id}", reviewId)
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"HIDE"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("HIDDEN"));

        mockMvc.perform(get("/api/products/{id}", product.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.averageRating").value(0.0))
            .andExpect(jsonPath("$.reviewCount").value(0));
    }

    @Test
    void approvedVariantReviewsAppearOnParentProduct() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product root = createProduct();
        var variant = productService.createVariant(root.getId(), new ProductVariantRequestDTO(
            "REVIEW-VARIANT-" + UUID.randomUUID(), "M", "Blue", new BigDecimal("15.00"), 2));
        OrderResponseDTO order = createOrder(customer, variant.id());
        mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk());
        String admin = createAdminToken();
        markDelivered(order.id(), admin);
        MvcResult result = mockMvc.perform(post("/api/products/{id}/reviews", variant.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reviewPayload(order.items().getFirst().id(), 5, "Great option")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.productId").value(root.getId()))
            .andReturn();
        long reviewId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(patch("/api/reviews/{id}", reviewId)
                .header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/products/{id}/reviews", root.getId()))
            .andExpect(jsonPath("$.totalReviews").value(1));
        mockMvc.perform(get("/api/products/{id}", root.getId()))
            .andExpect(jsonPath("$.reviewCount").value(1));
    }

    @Test
    void variantMutationRequiresAdminAndValidUniqueOptions() throws Exception {
        Product root = createProduct();
        AuthResponseDTO customer = registerUser();
        String payload = "{\"sku\":\"ADMIN-VARIANT\",\"size\":\"M\",\"color\":\"Blue\",\"price\":15.00,\"stockQuantity\":3}";
        mockMvc.perform(post("/api/products/{id}/variants", root.getId())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isForbidden());
        String admin = createAdminToken();
        MvcResult result = mockMvc.perform(post("/api/products/{id}/variants", root.getId())
                .header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.variantSize").value("M"))
            .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(post("/api/products/{id}/variants", root.getId())
                .header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"OTHER\",\"size\":\" m \",\"color\":\"blue\",\"price\":10,\"stockQuantity\":1}"))
            .andExpect(status().isConflict());
        mockMvc.perform(put("/api/products/{id}/variants/{variantId}", root.getId(), id)
                .header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"ADMIN-VARIANT\",\"size\":\"L\",\"price\":15.00}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/products/{id}/variants/{variantId}", root.getId(), id)
                .header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"ADMIN-VARIANT\",\"size\":\"L\",\"price\":15.00,\"stockQuantity\":4}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variantSize").value("L"))
            .andExpect(jsonPath("$.stockQuantity").value(4));
    }

    private AuthResponseDTO registerUser() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "review-" + UUID.randomUUID() + "@example.com",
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
        product.setSku("REVIEW-" + UUID.randomUUID());
        product.setName("Reviewed item");
        product.setPrice(new BigDecimal("12.50"));
        product.setStockQuantity(4);
        return productRepository.saveAndFlush(product);
    }

    private OrderResponseDTO createOrder(AuthResponseDTO customer, Long productId) throws Exception {
        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(productId, 1)),
            createAddress(customer)
        );
        MvcResult result = mockMvc.perform(post("/api/orders")
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), OrderResponseDTO.class);
    }

    private void markDelivered(Long orderId, String adminToken) throws Exception {
        mockMvc.perform(patch("/api/orders/{id}/status", orderId)
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"status":"SHIPPED","carrier":"Test carrier","trackingNumber":"TRACK-REVIEW"}
                    """))
            .andExpect(status().isOk());
        mockMvc.perform(patch("/api/orders/{id}/status", orderId)
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"status":"DELIVERED"}
                    """))
            .andExpect(status().isOk());
    }

    private long createAddress(AuthResponseDTO customer) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/addresses")
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "label":"Home",
                      "recipientName":"Taylor Customer",
                      "phone":"555-0100",
                      "addressLine1":"123 Main Street",
                      "city":"Springfield",
                      "region":"CA",
                      "postalCode":"90210",
                      "country":"US",
                      "defaultAddress":true
                    }
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String createAdminToken() {
        User admin = new User();
        admin.setEmail("review-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("test-password-hash");
        admin.setRole(Role.ADMIN);
        return jwtService.generateToken(userRepository.saveAndFlush(admin));
    }

    private String reviewPayload(long orderItemId, int rating, String reviewText) {
        return """
            {"orderItemId":%d,"rating":%d,"reviewText":"%s"}
            """.formatted(orderItemId, rating, reviewText);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
