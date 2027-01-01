package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.repository.GuestOrderClaimTokenRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:guest_order_claim_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class GuestOrderClaimIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper objectMapper;
    @Autowired private ProductService productService;
    @Autowired private OrderRepository orderRepository;
    @Autowired private GuestOrderClaimTokenRepository claimTokenRepository;
    @Autowired private NotificationOutboxRepository notificationOutboxRepository;

    @Test
    void requiresMatchingAccountAndEmailConfirmationBeforeClaimingOrder() throws Exception {
        String customerEmail = "claim-" + UUID.randomUUID() + "@example.com";
        ProductResponseDTO product = productService.createProduct(new ProductRequestDTO(
            "CLAIM-" + UUID.randomUUID(), "Claimable item", new BigDecimal("12.00"), 4));
        String guestKey = UUID.randomUUID().toString();
        MvcResult guestCheckout = mockMvc.perform(post("/api/guest-orders")
                .header("Idempotency-Key", guestKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(guestCheckoutBody(customerEmail, product.id())))
            .andExpect(status().isCreated())
            .andReturn();
        JsonNode guestResponse = objectMapper.readTree(guestCheckout.getResponse().getContentAsString());
        long orderId = guestResponse.path("order").path("id").asLong();
        String accessToken = guestResponse.path("accessToken").asText();

        AuthResponseDTO otherCustomer = register("other-" + UUID.randomUUID() + "@example.com");
        mockMvc.perform(post("/api/account/guest-orders/claim")
                .header("Authorization", "Bearer " + otherCustomer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"guestAccessToken\":\"" + accessToken + "\"}"))
            .andExpect(status().isForbidden());

        AuthResponseDTO customer = register(customerEmail);
        mockMvc.perform(get("/api/account").header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.emailVerified").value(false));
        mockMvc.perform(post("/api/account/guest-orders/claim")
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"guestAccessToken\":\"" + accessToken + "\"}"))
            .andExpect(status().isAccepted());

        var claimEmail = notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getRecipientEmail().equals(customerEmail)
                && entry.getSubject().startsWith("Confirm guest order claim"))
            .findFirst().orElseThrow();
        Matcher matcher = Pattern.compile("/claim-guest-order\\?token=([A-Za-z0-9_-]+)")
            .matcher(claimEmail.getBodyText());
        assertThat(matcher.find()).isTrue();
        String confirmationToken = matcher.group(1);
        assertThat(claimTokenRepository.findAll()).hasSize(1);
        assertThat(claimTokenRepository.findAll().get(0).getTokenHash()).doesNotContain(confirmationToken);

        mockMvc.perform(post("/api/guest-order-claims/complete")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + confirmationToken + "\"}"))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/account").header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.emailVerified").value(true));
        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.orderNumber").value(guestResponse.path("order").path("orderNumber").asText()));
        mockMvc.perform(get("/api/guest-orders").param("token", accessToken))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/guest-orders/returns")
                .header("X-Guest-Order-Token", accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Damaged\"}"))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/guest-orders/returns/1/tracking")
                .header("X-Guest-Order-Token", accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"carrier\":\"UPS\",\"trackingNumber\":\"123\"}"))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/guest-order-claims/complete")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + confirmationToken + "\"}"))
            .andExpect(status().isBadRequest());

        var claimedOrder = orderRepository.findById(orderId).orElseThrow();
        assertThat(claimedOrder.getUser().getEmail()).isEqualTo(customerEmail);
        assertThat(claimedOrder.getGuestEmail()).isNull();
        assertThat(claimedOrder.getGuestAccessTokenHash()).isNull();
        assertThat(claimedOrder.getIdempotencyKey()).isNotEqualTo(accessToken);
    }

    private String guestCheckoutBody(String email, Long productId) {
        return """
            {
              "email":"%s",
              "shippingAddress":{
                "label":"Delivery","recipientName":"Taylor Customer","phone":"555-0100",
                "addressLine1":"123 Main Street","city":"Springfield","region":"CA",
                "postalCode":"90210","country":"US","defaultAddress":false
              },
              "items":[{"productId":%d,"quantity":1}],
              "shippingOptionCode":"STANDARD"
            }
            """.formatted(email, productId);
    }

    private AuthResponseDTO register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RegisterRequestDTO(email, "Password123!"))))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
    }
}
