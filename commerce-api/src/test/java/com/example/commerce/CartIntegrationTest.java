package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.AbandonedCartReminderService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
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
    "spring.datasource.url=jdbc:h2:mem:cart_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class CartIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper objectMapper;

    @Autowired
    private ProductService productService;

    @Autowired
    private AbandonedCartReminderService abandonedCartReminders;

    @Autowired
    private NotificationOutboxRepository notificationOutboxRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void shouldManageCartItemsAndKeepCartsIsolatedByUser() throws Exception {
        AuthResponseDTO userA = registerCustomer();
        AuthResponseDTO userB = registerCustomer();
        ProductResponseDTO product = createProduct(10);

        addItem(userA, product.id(), 2).andExpect(status().isOk());
        addItem(userA, product.id(), 1)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalItems").value(3))
            .andExpect(jsonPath("$.subtotal").value(30.00))
            .andExpect(jsonPath("$.items[0].quantity").value(3));

        mockMvc.perform(get("/api/cart").header("Authorization", "Bearer " + userB.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items").isEmpty());

        mockMvc.perform(delete("/api/cart/items/{productId}", product.id())
                .header("Authorization", "Bearer " + userB.token()))
            .andExpect(status().isNoContent());
        assertThat(userRepository.findByEmailIgnoreCase(userB.email()).orElseThrow().getCartVersion()).isZero();

        mockMvc.perform(put("/api/cart/items/{productId}", product.id())
                .header("Authorization", "Bearer " + userB.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":4}"))
            .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/cart/items/{productId}", product.id())
                .header("Authorization", "Bearer " + userA.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":4}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].quantity").value(4));

        addItem(userA, product.id(), 7).andExpect(status().isConflict());

        mockMvc.perform(get("/api/cart").header("Authorization", "Bearer " + userA.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].quantity").value(4));
    }

    @Test
    void shouldCheckoutCartClearItAndReplayWithSameIdempotencyKey() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        var checkoutUser = userRepository.findByEmailIgnoreCase(customer.email()).orElseThrow();
        checkoutUser.setEmailVerified(true);
        userRepository.saveAndFlush(checkoutUser);
        ProductResponseDTO product = createProduct(8);
        addItem(customer, product.id(), 3).andExpect(status().isOk());
        mockMvc.perform(put("/api/account/notification-preferences/abandoned-cart")
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}"))
            .andExpect(status().isOk());
        assertThat(abandonedCartReminders.queueDueReminders(Instant.now().plus(Duration.ofHours(25)))).isEqualTo(1);
        var reminder = notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getEventKey().startsWith("cart-reminder:"))
            .findFirst().orElseThrow();
        assertThat(reminder.getBodyText()).contains("http://localhost:4200/checkout");
        assertThat(abandonedCartReminders.isCurrentReminder(reminder.getEventKey())).isTrue();
        long addressId = createAddress(customer);
        String idempotencyKey = UUID.randomUUID().toString();

        MvcResult checkout = mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingAddressId\":" + addressId + "}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.totalAmount").value(30.00))
            .andExpect(jsonPath("$.shippingAddress.addressLine1").value("123 Main Street"))
            .andReturn();
        String orderNumber = objectMapper.readTree(checkout.getResponse().getContentAsString())
            .get("orderNumber").asString();
        assertThat(notificationOutboxRepository.findById(reminder.getId()).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(abandonedCartReminders.isCurrentReminder(reminder.getEventKey())).isFalse();

        mockMvc.perform(get("/api/cart").header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items").isEmpty())
            .andExpect(jsonPath("$.totalItems").value(0))
            .andExpect(jsonPath("$.subtotal").value(0));

        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(5);

        mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingAddressId\":" + addressId + "}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.orderNumber").value(orderNumber));

        mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingAddressId\":" + addressId + "}"))
            .andExpect(status().isBadRequest());

        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(5);
    }

    @Test
    void shouldQueueOneOptInReminderPerCartRevisionAndCancelItWhenOptedOut() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        var reminderUser = userRepository.findByEmailIgnoreCase(customer.email()).orElseThrow();
        reminderUser.setEmailVerified(true);
        userRepository.saveAndFlush(reminderUser);
        ProductResponseDTO product = createProduct(5);
        addItem(customer, product.id(), 1).andExpect(status().isOk());
        String customerToken = "Bearer " + customer.token();

        mockMvc.perform(get("/api/account/notification-preferences/abandoned-cart")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.enabled").value(false));
        mockMvc.perform(put("/api/account/notification-preferences/abandoned-cart")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.enabled").value(true));

        Instant firstScan = Instant.now().plus(Duration.ofHours(25));
        assertThat(abandonedCartReminders.queueDueReminders(Instant.now().plus(Duration.ofHours(23)))).isZero();
        assertThat(abandonedCartReminders.queueDueReminders(firstScan)).isEqualTo(1);
        assertThat(abandonedCartReminders.queueDueReminders(firstScan)).isZero();
        var firstReminder = notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getEventKey().startsWith("cart-reminder:"))
            .findFirst().orElseThrow();
        assertThat(firstReminder.getBodyText()).contains(product.sku()).contains("/checkout");

        addItem(customer, product.id(), 1).andExpect(status().isOk());
        assertThat(abandonedCartReminders.isCurrentReminder(firstReminder.getEventKey())).isFalse();
        assertThat(notificationOutboxRepository.findById(firstReminder.getId()).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(abandonedCartReminders.queueDueReminders(Instant.now().plus(Duration.ofHours(25))))
            .isEqualTo(1);
        var currentReminder = notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getEventKey().startsWith("cart-reminder:"))
            .filter(entry -> entry.getStatus() == NotificationOutboxStatus.PENDING)
            .findFirst().orElseThrow();

        mockMvc.perform(put("/api/account/notification-preferences/abandoned-cart")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.enabled").value(false));
        assertThat(notificationOutboxRepository.findById(currentReminder.getId()).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.CANCELLED);
    }

    @Test
    void shouldRejectCartAccessWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/cart")).andExpect(status().isUnauthorized());
    }

    @Test
    void variantsHaveSeparateCartLinesAndImmutableOrderSnapshots() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(2);
        ProductResponseDTO variant = productService.createVariant(product.id(),
            new ProductVariantRequestDTO("BLUE-" + UUID.randomUUID(), "M", "Blue", new BigDecimal("14.00"), 2));
        ProductResponseDTO second = productService.createVariant(product.id(),
            new ProductVariantRequestDTO("RED-" + UUID.randomUUID(), "L", "Red", new BigDecimal("17.00"), 1));

        addItem(customer, product.id(), 1).andExpect(status().isOk());
        addItem(customer, variant.id(), 2).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[1].variantSize").value("M"))
            .andExpect(jsonPath("$.items[1].variantColor").value("Blue"));
        addItem(customer, second.id(), 2).andExpect(status().isConflict());
        addItem(customer, second.id(), 1).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(3))
            .andExpect(jsonPath("$.subtotal").value(55.00));

        long addressId = createAddress(customer);
        MvcResult quote = mockMvc.perform(post("/api/cart/checkout/quote")
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingAddressId\":" + addressId + "}"))
            .andExpect(status().isOk()).andReturn();
        BigDecimal quotedTotal = objectMapper.readTree(quote.getResponse().getContentAsString())
            .get("totalAmount").decimalValue();
        productService.updateVariant(product.id(), variant.id(),
            new ProductVariantRequestDTO(variant.sku(), "M", "Blue", new BigDecimal("16.00"), 2));
        mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingAddressId\":" + addressId + ",\"quotedTotalAmount\":" + quotedTotal + "}"))
            .andExpect(status().isConflict());
        assertThat(productService.getProductById(variant.id()).stockQuantity()).isEqualTo(2);
        productService.updateVariant(product.id(), variant.id(),
            new ProductVariantRequestDTO(variant.sku(), "M", "Blue", new BigDecimal("14.00"), 2));
        MvcResult result = mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingAddressId\":" + addressId + "}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.items[1].variantSizeSnapshot").value("M"))
            .andExpect(jsonPath("$.items[1].variantColorSnapshot").value("Blue"))
            .andReturn();
        long orderId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        assertThat(productService.getProductById(variant.id()).stockQuantity()).isZero();
        productService.updateVariant(product.id(), variant.id(),
            new ProductVariantRequestDTO(variant.sku(), "XL", "Green", new BigDecimal("99.00"), 0));
        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[1].variantSizeSnapshot").value("M"))
            .andExpect(jsonPath("$.items[1].variantColorSnapshot").value("Blue"))
            .andExpect(jsonPath("$.items[1].unitPriceSnapshot").value(14.00));
        mockMvc.perform(post("/api/orders/{id}/cancel", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk());
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(2);
        assertThat(productService.getProductById(variant.id()).stockQuantity()).isEqualTo(2);
        assertThat(productService.getProductById(second.id()).stockQuantity()).isEqualTo(1);
    }

    private ProductResponseDTO createProduct(int stock) {
        return productService.createProduct(new ProductRequestDTO(
            "CART-SKU-" + UUID.randomUUID(),
            "Cart Test Item",
            new BigDecimal("10.00"),
            stock
        ));
    }

    private org.springframework.test.web.servlet.ResultActions addItem(
        AuthResponseDTO customer,
        Long productId,
        int quantity
    ) throws Exception {
        return mockMvc.perform(post("/api/cart/items/{productId}", productId)
            .header("Authorization", "Bearer " + customer.token())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(new com.example.commerce.dto.CartItemRequestDTO(quantity))));
    }

    private AuthResponseDTO registerCustomer() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "cart-" + UUID.randomUUID() + "@example.com",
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