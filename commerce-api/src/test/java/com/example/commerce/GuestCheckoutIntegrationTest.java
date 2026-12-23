package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:guest_checkout_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.payment.provider=mock"
})
@AutoConfigureMockMvc
@Transactional
class GuestCheckoutIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper objectMapper;
    @Autowired private ProductService productService;

    @Test
    void guestCanCheckoutTrackAndPayWithEmailLinkToken() throws Exception {
        ProductResponseDTO product = productService.createProduct(new ProductRequestDTO(
            "GUEST-" + UUID.randomUUID(), "Guest item", new BigDecimal("20.00"), 5));
        String request = """
            {
              "email":"guest@example.com",
              "shippingAddress":{
                "label":"Delivery","recipientName":"Taylor Customer","phone":"555-0100",
                "addressLine1":"123 Main Street","city":"Springfield","region":"CA",
                "postalCode":"90210","country":"US","defaultAddress":false
              },
              "items":[{"productId":%d,"quantity":2}],
              "shippingOptionCode":"STANDARD"
            }
            """.formatted(product.id());
        String key = UUID.randomUUID().toString();

        mockMvc.perform(post("/api/guest-orders/quote")
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subtotalAmount").value(40.00));

        MvcResult created = mockMvc.perform(post("/api/guest-orders")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.order.orderNumber").isNotEmpty())
            .andExpect(jsonPath("$.accessToken").value(key))
            .andReturn();
        JsonNode response = objectMapper.readTree(created.getResponse().getContentAsString());
        long orderId = response.path("order").path("id").asLong();
        String orderNumber = response.path("order").path("orderNumber").asText();
        assertThat(response.path("order").path("idempotencyKey").isNull()).isTrue();
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(3);

        mockMvc.perform(post("/api/guest-orders")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.order.orderNumber").value(orderNumber));
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(3);

        mockMvc.perform(get("/api/guest-orders").param("token", key))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.order.id").value(orderId))
            .andExpect(jsonPath("$.order.shippingAddress.recipientName").value("Taylor Customer"));

        mockMvc.perform(get("/api/guest-orders").param("token", UUID.randomUUID().toString()))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"STRIPE\"}"))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .header("X-Guest-Order-Token", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"STRIPE\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        mockMvc.perform(get("/api/orders/{id}/payments", orderId)
                .header("X-Guest-Order-Token", key))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    }
}
