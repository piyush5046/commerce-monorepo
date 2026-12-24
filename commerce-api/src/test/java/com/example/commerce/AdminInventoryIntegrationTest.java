package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.PriceDropAlertSubscriptionRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:admin_inventory_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class AdminInventoryIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired ProductService products;
    @Autowired UserRepository users;
    @Autowired JwtService jwtService;
    @Autowired StockAlertSubscriptionRepository subscriptions;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired PriceDropAlertSubscriptionRepository priceDropSubscriptions;

    String admin;
    String customer;
    User customerUser;
    ProductResponseDTO root;
    ProductResponseDTO variant;

    @BeforeEach
    void setUp() {
        admin = token(user(Role.ADMIN));
        customerUser = user(Role.CUSTOMER);
        customer = token(customerUser);
        root = products.createProduct(new ProductRequestDTO("INV-ROOT", "Chair", new BigDecimal("10.00"), 0));
        variant = products.createVariant(root.id(),
            new ProductVariantRequestDTO("INV-BLUE", "M", "Blue", new BigDecimal("12.00"), 3));
        products.createProduct(new ProductRequestDTO("INV-OTHER", "Desk", new BigDecimal("20.00"), 7));
    }

    @Test
    void protectsInventoryAndServesTheSpaRoute() throws Exception {
        mockMvc.perform(get("/api/admin/inventory")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", customer))
            .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/inventory/{id}", root.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":5}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/inventory")).andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void filtersAndPaginatesEachSkuWithCorrectProductName() throws Exception {
        products.updateProduct(root.id(), new ProductRequestDTO("INV-ROOT", "Updated Chair", new BigDecimal("10.00"), 0));
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", admin)
                .param("status", "low_stock").param("threshold", "3").param("q", "updated chair"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].id").value(variant.id()))
            .andExpect(jsonPath("$.items[0].productId").value(root.id()))
            .andExpect(jsonPath("$.items[0].name").value("Updated Chair"))
            .andExpect(jsonPath("$.items[0].color").value("Blue"));
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", admin)
                .param("status", "low_stock").param("threshold", "2"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", admin)
                .param("status", "out_of_stock"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].id").value(root.id()));
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", admin)
                .param("status", "in_stock").param("size", "1").param("page", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.items[0].sku").value("INV-OTHER"));
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", admin).param("q", "%"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", admin).param("threshold", "0"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", admin).param("status", "unknown"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/inventory").header("Authorization", admin).param("size", "101"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void updatesStockSafelyAndNotifiesWishlistSubscribers() throws Exception {
        mockMvc.perform(put("/api/admin/inventory/{id}", variant.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":3,\"stockQuantity\":0}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.stockQuantity").value(0));
        mockMvc.perform(get("/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                    root.id(), variant.id()))
            .andExpect(status().isUnauthorized());
        ProductResponseDTO unrelatedRoot = products.createProduct(
            new ProductRequestDTO("INV-UNRELATED", "Unrelated", new BigDecimal("5.00"), 0)
        );
        mockMvc.perform(get("/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                    unrelatedRoot.id(), variant.id()).header("Authorization", customer))
            .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/admin/inventory/{id}", variant.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":1}"))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                    root.id(), variant.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isConflict());
        mockMvc.perform(put("/api/admin/inventory/{id}", variant.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":1,\"stockQuantity\":0}"))
            .andExpect(status().isOk());
        ProductResponseDTO otherVariant = products.createVariant(root.id(),
            new ProductVariantRequestDTO("INV-RED", "M", "Red", new BigDecimal("12.00"), 0));
        mockMvc.perform(put("/api/wishlist/{id}/stock-alert", root.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isOk());
        var subscription = subscriptions.findByUserIdAndProductId(customerUser.getId(), root.id()).orElseThrow();
        mockMvc.perform(get("/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                    root.id(), variant.id()).header("Authorization", customer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variantId").value(variant.id()))
            .andExpect(jsonPath("$.notifyWhenAvailable").value(false));
        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                    root.id(), variant.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyWhenAvailable").value(true));
        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                    root.id(), variant.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isOk());
        var variantSubscription = subscriptions.findByUserIdAndProductId(
            customerUser.getId(), variant.id()
        ).orElseThrow();
        assertThat(variantSubscription.getNotificationGeneration()).isEqualTo(1);
        User otherCustomer = user(Role.CUSTOMER);
        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                    root.id(), otherVariant.id()).header("Authorization", token(otherCustomer))
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isOk());
        var otherVariantSubscription = subscriptions.findByUserIdAndProductId(
            otherCustomer.getId(), otherVariant.id()
        ).orElseThrow();

        mockMvc.perform(put("/api/admin/inventory/{id}", variant.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":4}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.stockQuantity").value(4));
        assertThat(subscription.isActive()).isFalse();
        assertThat(variantSubscription.isActive()).isFalse();
        assertThat(otherVariantSubscription.isActive()).isTrue();
        assertThat(outbox.findAll()).hasSize(2);
        assertThat(outbox.findAll().stream().map(entry -> entry.getBodyText()).toList())
            .anyMatch(body -> body.contains("Size: M, Color: Blue"));
        mockMvc.perform(put("/api/admin/inventory/{id}", variant.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":8}"))
            .andExpect(status().isConflict());
        assertThat(outbox.findAll()).hasSize(2);
        assertThat(products.getProductById(variant.id()).stockQuantity()).isEqualTo(4);
        mockMvc.perform(put("/api/admin/inventory/{id}", variant.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":4,\"stockQuantity\":0}"))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                    root.id(), variant.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isOk());
        assertThat(variantSubscription.getNotificationGeneration()).isEqualTo(2);
        mockMvc.perform(put("/api/admin/inventory/{id}", variant.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":2}"))
            .andExpect(status().isOk());
        assertThat(variantSubscription.isActive()).isFalse();
        assertThat(outbox.findByEventKey("stock-alert:" + variantSubscription.getId() + ":2")).isPresent();
        assertThat(outbox.findAll()).hasSize(3);
        mockMvc.perform(put("/api/admin/inventory/{id}", root.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":-1}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/inventory/{id}", root.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"stockQuantity\":2}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/inventory/{id}", root.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":1.5}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/inventory/{id}", root.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0.5,\"stockQuantity\":1}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/inventory/{id}", root.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":2147483648}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/inventory/{id}", root.id()).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":0,\"stockQuantity\":2}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.stockQuantity").value(2));
    }

    @Test
    void priceDropAlertsAreScopedToTheSelectedVariant() throws Exception {
        ProductResponseDTO redVariant = products.createVariant(root.id(),
            new ProductVariantRequestDTO("INV-RED", "L", "Red", new BigDecimal("20.00"), 0));
        User redCustomer = user(Role.CUSTOMER);
        mockMvc.perform(get("/api/wishlist/{productId}/variants/{variantId}/price-drop-alert",
                    root.id(), variant.id()))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/wishlist/{productId}/variants/{variantId}/price-drop-alert",
                    root.id(), variant.id()).header("Authorization", customer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variantId").value(variant.id()))
            .andExpect(jsonPath("$.notifyOnPriceDrop").value(false));
        ProductResponseDTO unrelatedRoot = products.createProduct(
            new ProductRequestDTO("INV-PRICE-UNRELATED", "Unrelated chair", new BigDecimal("8.00"), 0)
        );
        mockMvc.perform(get("/api/wishlist/{productId}/variants/{variantId}/price-drop-alert",
                    unrelatedRoot.id(), variant.id()).header("Authorization", customer))
            .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/price-drop-alert",
                    root.id(), variant.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyOnPriceDrop\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyOnPriceDrop").value(true));
        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/price-drop-alert",
                    root.id(), redVariant.id()).header("Authorization", token(redCustomer))
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyOnPriceDrop\":true}"))
            .andExpect(status().isOk());

        var blueAlert = priceDropSubscriptions.findByUserIdAndProductId(
            customerUser.getId(), variant.id()
        ).orElseThrow();
        var redAlert = priceDropSubscriptions.findByUserIdAndProductId(
            redCustomer.getId(), redVariant.id()
        ).orElseThrow();
        assertThat(blueAlert.getReferencePrice()).isEqualByComparingTo("12.00");
        assertThat(redAlert.getReferencePrice()).isEqualByComparingTo("20.00");

        products.updateProduct(root.id(),
            new ProductRequestDTO("INV-ROOT", "Chair", new BigDecimal("9.00"), 0));
        assertThat(outbox.findAll()).isEmpty();
        products.updateVariant(root.id(), redVariant.id(),
            new ProductVariantRequestDTO("INV-RED", "L", "Red", new BigDecimal("19.00"), 0));
        assertThat(blueAlert.isActive()).isTrue();
        assertThat(redAlert.isActive()).isFalse();
        assertThat(outbox.findAll()).singleElement().satisfies(notification -> {
            assertThat(notification.getRecipientEmail()).isEqualTo(redCustomer.getEmail());
            assertThat(notification.getBodyText())
                .contains("Color: Red", "USD 20.00 to USD 19.00");
        });

        products.updateVariant(root.id(), variant.id(),
            new ProductVariantRequestDTO("INV-BLUE", "M", "Blue", new BigDecimal("11.00"), 3));
        assertThat(blueAlert.isActive()).isFalse();
        assertThat(outbox.findAll()).hasSize(2);
        assertThat(outbox.findAll().stream().map(notification -> notification.getBodyText()).toList())
            .anyMatch(body -> body.contains("Color: Blue") && body.contains("USD 12.00 to USD 11.00"));

        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/price-drop-alert",
                    root.id(), variant.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyOnPriceDrop\":true}"))
            .andExpect(status().isOk());
        assertThat(blueAlert.getNotificationGeneration()).isEqualTo(2);
        assertThat(blueAlert.getReferencePrice()).isEqualByComparingTo("11.00");
        mockMvc.perform(put("/api/wishlist/{productId}/variants/{variantId}/price-drop-alert",
                    root.id(), variant.id()).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"notifyOnPriceDrop\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyOnPriceDrop").value(false));
        products.updateVariant(root.id(), variant.id(),
            new ProductVariantRequestDTO("INV-BLUE", "M", "Blue", new BigDecimal("10.00"), 3));
        assertThat(outbox.findAll()).hasSize(2);
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("inventory-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }
}
