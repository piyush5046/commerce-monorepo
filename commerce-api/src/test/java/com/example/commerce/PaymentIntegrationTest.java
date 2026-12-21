package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:payment_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class PaymentIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired ProductRepository productRepository;
    @Autowired PaymentRepository paymentRepository;

    @Test
    void shouldRecordSucceededPaymentAndReplayItIdempotently() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = new Product();
        product.setSku("PAY-SKU-" + System.nanoTime());
        product.setName("Payment Item");
        product.setPrice(new BigDecimal("30.00"));
        product.setStockQuantity(4);
        product = productRepository.saveAndFlush(product);

        OrderResponseDTO order = createOrder(customer, product.getId());
        String paymentKey = UUID.randomUUID().toString();

        MvcResult first = mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", paymentKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"))
            .andReturn();

        mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", paymentKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        assertThat(paymentRepository.findByIdempotencyKey(paymentKey)).isPresent();
    }

    @Test
    void shouldRecordFailedPaymentAndAllowRetry() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = new Product();
        product.setSku("FAIL-PAY-SKU-" + System.nanoTime());
        product.setName("Failed Payment Item");
        product.setPrice(new BigDecimal("15.00"));
        product.setStockQuantity(3);
        product = productRepository.saveAndFlush(product);

        OrderResponseDTO order = createOrder(customer, product.getId());

        mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_FAILURE\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("FAILED"));

        mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        assertThat(paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.id()).get().getStatus())
            .isEqualTo(PaymentStatus.SUCCEEDED);
    }

    private AuthResponseDTO registerUser() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO("pay-" + UUID.randomUUID() + "@example.com", "Password123!");
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
    }

    private OrderResponseDTO createOrder(AuthResponseDTO customer, Long productId) throws Exception {
        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(productId, 1)),
            createAddress(customer)
        );
        MvcResult result = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), OrderResponseDTO.class);
    }

    private long createAddress(AuthResponseDTO customer) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/addresses")
                .header("Authorization", "Bearer " + customer.token())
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
}
