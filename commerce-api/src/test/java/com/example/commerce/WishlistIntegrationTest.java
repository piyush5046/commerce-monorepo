package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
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
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:wishlist_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class WishlistIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper objectMapper;
    @Autowired private ProductService productService;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtService jwtService;
    @Autowired private StockAlertSubscriptionRepository alertRepository;
    @Autowired private NotificationOutboxRepository outboxRepository;

    @Test
    void shouldManageWishlistAndNotifyOnAdminRestockOnlyOncePerSubscription() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        AuthResponseDTO anotherCustomer = registerCustomer();
        ProductResponseDTO product = createProduct(0);

        mockMvc.perform(get("/api/wishlist"))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/wishlist/{productId}", product.id())
                .header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.productId").value(product.id()))
            .andExpect(jsonPath("$.notifyWhenAvailable").value(false));

        mockMvc.perform(post("/api/wishlist/{productId}", product.id())
                .header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk());

        mockMvc.perform(put("/api/wishlist/{productId}/stock-alert", product.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyWhenAvailable":true}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyWhenAvailable").value(true));

        mockMvc.perform(get("/api/wishlist").header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].notifyWhenAvailable").value(true));
        mockMvc.perform(get("/api/wishlist").header("Authorization", bearer(anotherCustomer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(delete("/api/wishlist/{productId}", product.id())
                .header("Authorization", bearer(anotherCustomer.token())))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/wishlist").header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1));

        StockAlertSubscription subscription = alertRepository
            .findByUserIdAndProductId(userId(customer), product.id()).orElseThrow();
        updateStock(product, 4);
        assertThat(outboxRepository.findByEventKey(alertKey(subscription))).isPresent();
        assertThat(outboxRepository.findByEventKey(alertKey(subscription)).orElseThrow().getRecipientEmail())
            .isEqualTo(customer.email());

        mockMvc.perform(get("/api/wishlist").header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].notifyWhenAvailable").value(false));

        mockMvc.perform(put("/api/wishlist/{productId}/stock-alert", product.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyWhenAvailable":true}
                    """))
            .andExpect(status().isConflict());

        updateStock(product, 0);
        mockMvc.perform(put("/api/wishlist/{productId}/stock-alert", product.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyWhenAvailable":true}
                    """))
            .andExpect(status().isOk());
        updateStock(product, 2);

        assertThat(subscription.getNotificationGeneration()).isEqualTo(2);
        assertThat(outboxRepository.findByEventKey(alertKey(subscription))).isPresent();
        updateStock(product, 3);
        assertThat(outboxRepository.findByEventKey(alertKey(subscription))).isPresent();

        mockMvc.perform(delete("/api/wishlist/{productId}", product.id())
                .header("Authorization", bearer(customer.token())))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/wishlist").header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());
        assertThat(alertRepository.findByUserIdAndProductId(userId(customer), product.id())
            .orElseThrow().isActive()).isFalse();
    }

    @Test
    void shouldNotifyWhenOrderCancellationRestoresAnOutOfStockProduct() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(1);
        long addressId = createAddress(customer);
        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.id(), 1)),
            addressId
        );
        MvcResult orderResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        OrderResponseDTO order = objectMapper.readValue(
            orderResult.getResponse().getContentAsString(),
            OrderResponseDTO.class
        );
        assertThat(productService.getProductById(product.id()).stockQuantity()).isZero();

        mockMvc.perform(put("/api/wishlist/{productId}/stock-alert", product.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyWhenAvailable":true}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyWhenAvailable").value(true));
        StockAlertSubscription subscription = alertRepository
            .findByUserIdAndProductId(userId(customer), product.id()).orElseThrow();

        mockMvc.perform(post("/api/orders/{id}/cancel", order.id())
                .header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(1);
        assertThat(outboxRepository.findByEventKey(alertKey(subscription))).isPresent();
    }

    @Test
    void cancellationOfVariantNotifiesParentSubscribers() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(0);
        var variant = productService.createVariant(product.id(), new ProductVariantRequestDTO(
            "VARIANT-" + UUID.randomUUID(), "M", "Blue", new BigDecimal("20.00"), 1));
        mockMvc.perform(put("/api/wishlist/{id}/stock-alert", product.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isConflict());
        long addressId = createAddress(customer);
        MvcResult result = mockMvc.perform(post("/api/orders")
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateOrderRequestDTO(
                    List.of(new OrderItemRequestDTO(variant.id(), 1)), addressId))))
            .andExpect(status().isCreated()).andReturn();
        long orderId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(put("/api/wishlist/{id}/stock-alert", product.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isOk());
        StockAlertSubscription subscription = alertRepository
            .findByUserIdAndProductId(userId(customer), product.id()).orElseThrow();
        mockMvc.perform(post("/api/orders/{id}/cancel", orderId)
                .header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk());
        assertThat(outboxRepository.findByEventKey(alertKey(subscription))).isPresent();
        mockMvc.perform(get("/api/wishlist").header("Authorization", bearer(customer.token())))
            .andExpect(jsonPath("$[0].stockQuantity").value(1))
            .andExpect(jsonPath("$[0].notifyWhenAvailable").value(false));
    }

    private ProductResponseDTO createProduct(int stock) {
        return productService.createProduct(new ProductRequestDTO(
            "WISHLIST-" + UUID.randomUUID(),
            "Wishlist item",
            new BigDecimal("19.99"),
            stock
        ));
    }

    private void updateStock(ProductResponseDTO product, int stock) {
        productService.updateProduct(product.id(), new ProductRequestDTO(
            product.sku(),
            product.name(),
            product.price(),
            stock
        ));
    }

    private AuthResponseDTO registerCustomer() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "wishlist-" + UUID.randomUUID() + "@example.com",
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

    private long userId(AuthResponseDTO customer) {
        return userRepository.findByEmailIgnoreCase(customer.email()).orElseThrow().getId();
    }

    private String alertKey(StockAlertSubscription subscription) {
        return "stock-alert:" + subscription.getId() + ":"
            + subscription.getNotificationGeneration();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
