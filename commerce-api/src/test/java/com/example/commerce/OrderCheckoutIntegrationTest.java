package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.OrderStatus;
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
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:orders_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class OrderCheckoutIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper objectMapper;

    @Autowired
    private ProductService productService;

    @Test
    void shouldSupportIdempotentReplayAndStockRestorationOnCancel() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        long addressId = createAddress(customer);
        ProductResponseDTO product = productService.createProduct(
            new ProductRequestDTO(
                "ORD-SKU-" + System.nanoTime(),
                "Mechanical Keycap Set",
                new BigDecimal("45.00"),
                10
            )
        );

        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.id(), 3)),
            addressId
        );
        String body = objectMapper.writeValueAsString(request);
        String idempotencyKey = UUID.randomUUID().toString();

        // 1. First checkout -> 201 Created, stock drops 10 -> 7
        MvcResult firstResult = mockMvc.perform(post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", idempotencyKey)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.totalAmount").value(135.00))
            .andReturn();

        OrderResponseDTO firstOrder = objectMapper.readValue(
            firstResult.getResponse().getContentAsString(),
            OrderResponseDTO.class
        );
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(7);

        // 2. Replay with same Idempotency-Key -> same orderNumber, stock stays 7
        mockMvc.perform(post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", idempotencyKey)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.orderNumber").value(firstOrder.orderNumber()));

        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(7);

        // 3. Cancel order -> CANCELLED, stock restored 7 -> 10
        mockMvc.perform(post("/api/orders/{id}/cancel", firstOrder.id())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value(OrderStatus.CANCELLED.name()));

        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(10);

        // Repeating cancellation must not restore the same quantity again.
        mockMvc.perform(post("/api/orders/{id}/cancel", firstOrder.id())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value(OrderStatus.CANCELLED.name()));

        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(10);
    }

    @Test
    void shouldReturn409ConflictAndRollbackStockWhenInsufficient() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        long addressId = createAddress(customer);
        ProductResponseDTO product = productService.createProduct(
            new ProductRequestDTO(
                "LOW-SKU-" + System.nanoTime(),
                "Limited Cable",
                new BigDecimal("19.99"),
                2
            )
        );

        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.id(), 5)),
            addressId
        );

        mockMvc.perform(post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409));

        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(2);
    }

    private AuthResponseDTO registerCustomer() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "checkout-" + UUID.randomUUID() + "@example.com",
            "Password123!"
        );
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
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