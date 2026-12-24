package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import com.example.commerce.entity.PriceDropAlertSubscription;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.entity.WishlistGiftReservation;
import com.example.commerce.entity.WishlistShareLink;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.PriceDropAlertSubscriptionRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.repository.WishlistGiftReservationRepository;
import com.example.commerce.repository.WishlistItemRepository;
import com.example.commerce.repository.WishlistShareLinkRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.GiftRegistryEventReminderService;
import com.example.commerce.service.GiftReservationExpirationScheduler;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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
    @Autowired private PriceDropAlertSubscriptionRepository priceDropAlertRepository;
    @Autowired private WishlistShareLinkRepository wishlistShareLinkRepository;
    @Autowired private WishlistGiftReservationRepository wishlistGiftReservationRepository;
    @Autowired private WishlistItemRepository wishlistItemRepository;
    @Autowired private NotificationOutboxRepository outboxRepository;
    @Autowired private GiftRegistryEventReminderService giftRegistryEventReminderService;
    @Autowired private GiftReservationExpirationScheduler giftReservationExpirationScheduler;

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
    void variantStockAlertFiresWhenOrderCancellationRestoresTheSelectedSku() throws Exception {
        AuthResponseDTO buyer = registerCustomer();
        AuthResponseDTO watcher = registerCustomer();
        ProductResponseDTO root = createProduct(0);
        ProductResponseDTO variant = productService.createVariant(root.id(), new ProductVariantRequestDTO(
            "CANCEL-ALERT-" + UUID.randomUUID(),
            "M",
            "Blue",
            new BigDecimal("19.99"),
            1
        ));
        CreateOrderRequestDTO orderRequest = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(variant.id(), 1)),
            createAddress(buyer)
        );
        MvcResult orderResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", bearer(buyer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(orderRequest)))
            .andExpect(status().isCreated())
            .andReturn();
        long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString())
            .get("id").asLong();

        mockMvc.perform(put(
                "/api/wishlist/{productId}/variants/{variantId}/stock-alert",
                root.id(),
                variant.id()
            ).header("Authorization", bearer(watcher.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyWhenAvailable").value(true));
        var subscription = alertRepository.findByUserIdAndProductId(
            userId(watcher), variant.id()
        ).orElseThrow();

        mockMvc.perform(post("/api/orders/{id}/cancel", orderId)
                .header("Authorization", bearer(buyer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(subscription.isActive()).isFalse();
        var alert = outboxRepository.findByEventKey(
            "stock-alert:" + subscription.getId() + ":" + subscription.getNotificationGeneration()
        ).orElseThrow();
        assertThat(alert.getRecipientEmail()).isEqualTo(watcher.email());
        assertThat(alert.getBodyText())
            .contains("Size: M, Color: Blue")
            .contains("is back in stock");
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

    @Test
    void priceDropAlertsAreOneShotUseTheSubscribedPriceAndCanBeRearmedOrCancelled() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(4);
        String customerToken = bearer(customer.token());

        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyOnPriceDrop").value(false));
        mockMvc.perform(put("/api/wishlist/{id}/price-drop-alert", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyOnPriceDrop":true}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyOnPriceDrop").value(true));

        PriceDropAlertSubscription subscription = priceDropAlertRepository
            .findByUserIdAndProductId(userId(customer), product.id()).orElseThrow();
        assertThat(subscription.getReferencePrice()).isEqualByComparingTo("19.99");

        updatePrice(product, "25.00");
        updatePrice(product, "22.00");
        assertThat(outboxRepository.findByEventKey(priceDropAlertKey(subscription))).isEmpty();
        assertThat(subscription.isActive()).isTrue();

        updatePrice(product, "18.99");
        assertThat(subscription.isActive()).isFalse();
        assertThat(outboxRepository.findByEventKey(priceDropAlertKey(subscription))).isPresent()
            .get()
            .satisfies(notification -> {
                assertThat(notification.getRecipientEmail()).isEqualTo(customer.email());
                assertThat(notification.getBodyText()).contains("USD 22.00 to USD 18.99");
            });
        mockMvc.perform(get("/api/wishlist").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].notifyOnPriceDrop").value(false));

        updatePrice(product, "10.00");
        assertThat(outboxRepository.findByEventKey(priceDropAlertKey(subscription))).isPresent();
        mockMvc.perform(put("/api/wishlist/{id}/price-drop-alert", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyOnPriceDrop":true}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyOnPriceDrop").value(true));
        assertThat(subscription.getNotificationGeneration()).isEqualTo(2);
        assertThat(subscription.getReferencePrice()).isEqualByComparingTo("10.00");
        String secondGenerationKey = priceDropAlertKey(subscription);

        mockMvc.perform(put("/api/wishlist/{id}/price-drop-alert", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyOnPriceDrop":false}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyOnPriceDrop").value(false));
        updatePrice(product, "9.00");
        assertThat(outboxRepository.findByEventKey(secondGenerationKey)).isEmpty();
        assertThat(subscription.isActive()).isFalse();

        mockMvc.perform(put("/api/wishlist/{id}/price-drop-alert", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyOnPriceDrop":true}
                    """))
            .andExpect(status().isOk());
        assertThat(subscription.getNotificationGeneration()).isEqualTo(3);
        assertThat(subscription.getReferencePrice()).isEqualByComparingTo("9.00");
        updatePrice(product, "8.00");
        assertThat(outboxRepository.findByEventKey(priceDropAlertKey(subscription))).isPresent();
        assertThat(subscription.isActive()).isFalse();
    }

    @Test
    void queuesOneEventReminderWithTheUnpurchasedGiftCount() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        User owner = userRepository.findByEmailIgnoreCase(customer.email()).orElseThrow();
        owner.setEmailVerified(true);
        ProductResponseDTO product = createProduct(3);
        String customerToken = bearer(customer.token());
        LocalDate today = LocalDate.now();
        LocalDate eventDate = today.plusDays(8);

        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":3}"))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/share/event")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventName\":\"Wedding\",\"eventDate\":\"" + eventDate + "\"}"))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/wishlist/share").header("Authorization", customerToken))
            .andExpect(status().isOk());

        WishlistShareLink link = wishlistShareLinkRepository.findByUserIdAndDefaultRegistryTrue(userId(customer))
            .orElseThrow();
        var purchasedReservation = new WishlistGiftReservation();
        purchasedReservation.setShareLink(link);
        purchasedReservation.setWishlistItem(
            wishlistItemRepository.findByRegistryIdAndProductId(link.getId(), product.id()).orElseThrow()
        );
        purchasedReservation.setTokenHash(UUID.randomUUID().toString().replace("-", ""));
        purchasedReservation.setQuantity(1);
        purchasedReservation.setPurchased(true);
        purchasedReservation.setExpiresAt(Instant.now().plus(Duration.ofDays(30)));
        wishlistGiftReservationRepository.save(purchasedReservation);

        assertThat(giftRegistryEventReminderService.queueDueReminders(today, Instant.now())).isZero();
        LocalDate reminderDate = today.plusDays(7);
        mockMvc.perform(put("/api/wishlist/share/event")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventName\":\"Wedding\",\"eventDate\":\"" + reminderDate + "\"}"))
            .andExpect(status().isOk());

        assertThat(giftRegistryEventReminderService.queueDueReminders(today, Instant.now())).isEqualTo(1);
        String eventKey = "gift-registry-event-reminder:" + link.getId() + ":" + reminderDate
            + ":" + link.getEventReminderGeneration();
        var reminder = outboxRepository.findByEventKey(eventKey).orElseThrow();
        assertThat(reminder.getRecipientEmail()).isEqualTo(customer.email());
        assertThat(reminder.getSubject()).contains("Wedding");
        assertThat(reminder.getBodyText())
            .contains(reminderDate.toString())
            .contains("2 requested gift(s) remain unpurchased")
            .contains("/wishlist");
        assertThat(link.getEventReminderQueuedAt()).isNotNull();
        assertThat(giftRegistryEventReminderService.isCurrentReminder(eventKey, today)).isTrue();
        assertThat(giftRegistryEventReminderService.queueDueReminders(today, Instant.now())).isZero();
    }

    @Test
    void reminderPreferencesCanDisableAndRescheduleQueuedEmails() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        User owner = userRepository.findByEmailIgnoreCase(customer.email()).orElseThrow();
        owner.setEmailVerified(true);
        ProductResponseDTO product = createProduct(1);
        String customerToken = bearer(customer.token());
        LocalDate today = LocalDate.now();
        LocalDate initialEventDate = today.plusDays(8);

        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/share/event")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventName\":\"Wedding\",\"eventDate\":\"" + initialEventDate + "\"}"))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/wishlist/share").header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/wishlist/share").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.eventReminderEnabled").value(true))
            .andExpect(jsonPath("$.eventReminderDaysBefore").value(7));

        mockMvc.perform(put("/api/wishlist/share/reminder-settings")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"daysBefore\":2}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/wishlist/share/reminder-settings")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"daysBefore\":14}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.eventReminderDaysBefore").value(14));

        assertThat(giftRegistryEventReminderService.queueDueReminders(today, Instant.now())).isEqualTo(1);
        WishlistShareLink link = wishlistShareLinkRepository
            .findByUserIdAndDefaultRegistryTrue(userId(customer))
            .orElseThrow();
        String firstEventKey = "gift-registry-event-reminder:" + link.getId() + ":"
            + initialEventDate + ":" + link.getEventReminderGeneration();
        assertThat(giftRegistryEventReminderService.isCurrentReminder(firstEventKey, today)).isTrue();

        mockMvc.perform(put("/api/wishlist/share/reminder-settings")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false,\"daysBefore\":14}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.eventReminderEnabled").value(false));
        assertThat(giftRegistryEventReminderService.isCurrentReminder(firstEventKey, today)).isFalse();
        assertThat(giftRegistryEventReminderService.queueDueReminders(today, Instant.now())).isZero();

        mockMvc.perform(put("/api/wishlist/share/reminder-settings")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"daysBefore\":1}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.eventReminderEnabled").value(true));
        assertThat(giftRegistryEventReminderService.queueDueReminders(today, Instant.now())).isZero();
        LocalDate nextEventDate = today.plusDays(1);
        mockMvc.perform(put("/api/wishlist/share/event")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventName\":\"Wedding\",\"eventDate\":\"" + nextEventDate + "\"}"))
            .andExpect(status().isOk());
        assertThat(giftRegistryEventReminderService.queueDueReminders(today, Instant.now())).isEqualTo(1);

        String nextEventKey = "gift-registry-event-reminder:" + link.getId() + ":"
            + nextEventDate + ":" + link.getEventReminderGeneration();
        assertThat(nextEventKey).isNotEqualTo(firstEventKey);
        assertThat(giftRegistryEventReminderService.isCurrentReminder(nextEventKey, today)).isTrue();
        assertThat(giftRegistryEventReminderService.isCurrentReminder(firstEventKey, today)).isFalse();
    }

    @Test
    void sharedWishlistLinksExposeOnlyProductsAndCanBeReplacedOrRevoked() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(3);
        String customerToken = bearer(customer.token());
        mockMvc.perform(put("/api/wishlist/share/event")
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("""
                    {"eventName":"Wedding","eventDate":"2027-06-05","eventNote":"Please celebrate with us."}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false))
            .andExpect(jsonPath("$.eventName").value("Wedding"));
        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/wishlist").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].priority").value("NORMAL"));
        mockMvc.perform(put("/api/wishlist/{id}/priority", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("{\"priority\":\"HIGH\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.priority").value("HIGH"));
        mockMvc.perform(put("/api/wishlist/{id}/priority", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("{\"priority\":\"URGENT\"}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/wishlist/{id}/gift-note", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("""
                    {"giftNote":"  Blue, size M; please avoid wrapping.  "}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftNote").value("Blue, size M; please avoid wrapping."));
        mockMvc.perform(put("/api/wishlist/{id}/gift-note", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("{\"giftNote\":\"" + "x".repeat(501) + "\"}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/wishlist/{id}/gift-category", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("""
                    {"giftCategory":"  Kitchen  "}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftCategory").value("Kitchen"));
        mockMvc.perform(put("/api/wishlist/{id}/gift-category", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("{\"giftCategory\":\"" + "x".repeat(81) + "\"}"))
            .andExpect(status().isBadRequest());

        MvcResult firstResult = mockMvc.perform(post("/api/wishlist/share")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", containsString("no-store")))
            .andReturn();
        String firstToken = objectMapper.readTree(firstResult.getResponse().getContentAsString())
            .get("token").asText();
        assertThat(firstToken).hasSizeGreaterThan(40);
        WishlistShareLink storedLink = wishlistShareLinkRepository
            .findByUserIdAndDefaultRegistryTrue(userId(customer))
            .orElseThrow();
        assertThat(storedLink.getTokenHash()).hasSize(64).isNotEqualTo(firstToken);

        mockMvc.perform(get("/api/wishlist/share").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(true))
            .andExpect(jsonPath("$.closed").value(false))
            .andExpect(jsonPath("$.eventName").value("Wedding"))
            .andExpect(jsonPath("$.eventDate").value("2027-06-05"))
            .andExpect(jsonPath("$.eventNote").value("Please celebrate with us."));
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("{\"desiredQuantity\":3}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftDesiredQuantity").value(3))
            .andExpect(jsonPath("$.giftReservedQuantity").value(0));
        mockMvc.perform(get("/api/shared-wishlists/{token}", firstToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].productId").value(product.id()))
            .andExpect(jsonPath("$.items[0].name").value(product.name()))
            .andExpect(jsonPath("$.owner").doesNotExist())
            .andExpect(jsonPath("$.email").doesNotExist())
            .andExpect(jsonPath("$.items[0].notifyWhenAvailable").doesNotExist())
            .andExpect(jsonPath("$.items[0].giftReserved").value(false))
            .andExpect(jsonPath("$.items[0].giftDesiredQuantity").value(3))
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(3))
            .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
            .andExpect(jsonPath("$.items[0].giftNote")
                .value("Blue, size M; please avoid wrapping."))
            .andExpect(jsonPath("$.items[0].giftCategory").value("Kitchen"))
            .andExpect(jsonPath("$.closed").value(false))
            .andExpect(jsonPath("$.eventName").value("Wedding"))
            .andExpect(jsonPath("$.eventDate").value("2027-06-05"))
            .andExpect(jsonPath("$.eventNote").value("Please celebrate with us."))
            .andExpect(header().string("Cache-Control", containsString("no-store")));

        MvcResult reservationResult = mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                firstToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":2}"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", containsString("no-store")))
            .andExpect(jsonPath("$.quantity").value(2))
            .andExpect(jsonPath("$.expiresAt").isNotEmpty())
            .andReturn();
        String reservationToken = objectMapper.readTree(
            reservationResult.getResponse().getContentAsString()
        ).get("token").asText();
        WishlistGiftReservation reservation = wishlistGiftReservationRepository.findAll().get(0);
        assertThat(reservation.getTokenHash()).hasSize(64).isNotEqualTo(reservationToken);
        assertThat(reservation.getQuantity()).isEqualTo(2);
        mockMvc.perform(get("/api/shared-wishlists/reservations/{token}", reservationToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.available").value(true))
            .andExpect(jsonPath("$.expired").value(false))
            .andExpect(jsonPath("$.expiresAt").isNotEmpty())
            .andExpect(header().string("Cache-Control", containsString("no-store")));
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(3);
        mockMvc.perform(get("/api/shared-wishlists/{token}", firstToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftReserved").value(true))
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(2))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(1))
            .andExpect(jsonPath("$.items[0].buyerEmail").doesNotExist());
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                firstToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":2}"))
            .andExpect(status().isConflict());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("{\"desiredQuantity\":1}"))
            .andExpect(status().isConflict());
        mockMvc.perform(get("/api/wishlist").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].giftReserved").value(true))
            .andExpect(jsonPath("$[0].giftReservedQuantity").value(2));

        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                firstToken,
                product.id()
            ).contentType("application/json").content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.quantity").value(1));
        mockMvc.perform(get("/api/shared-wishlists/{token}", firstToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(3))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(0));

        MvcResult replacementResult = mockMvc.perform(post("/api/wishlist/share")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn();
        String replacementToken = objectMapper.readTree(
            replacementResult.getResponse().getContentAsString()
        ).get("token").asText();
        assertThat(replacementToken).isNotEqualTo(firstToken);
        mockMvc.perform(get("/api/shared-wishlists/{token}", firstToken))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/shared-wishlists/{token}", replacementToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.eventName").value("Wedding"))
            .andExpect(jsonPath("$.eventDate").value("2027-06-05"));
        mockMvc.perform(delete("/api/shared-wishlists/reservations/{token}", reservationToken))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/shared-wishlists/{token}", replacementToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(1))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(2));

        mockMvc.perform(delete("/api/wishlist/{id}/gift-reservation", product.id())
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftReserved").value(false))
            .andExpect(jsonPath("$.giftReservedQuantity").value(0));
        mockMvc.perform(get("/api/shared-wishlists/{token}", replacementToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftReserved").value(false));

        MvcResult thirdReservationResult = mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                replacementToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":3}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.quantity").value(3))
            .andReturn();
        String thirdReservationToken = objectMapper.readTree(
            thirdReservationResult.getResponse().getContentAsString()
        ).get("token").asText();

        mockMvc.perform(delete("/api/wishlist/share").header("Authorization", customerToken))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/shared-wishlists/{token}", replacementToken))
            .andExpect(status().isNotFound());
        mockMvc.perform(delete(
                "/api/shared-wishlists/reservations/{token}",
                thirdReservationToken
            ))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/wishlist/share").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false))
            .andExpect(jsonPath("$.closed").value(false))
            .andExpect(jsonPath("$.eventName").value("Wedding"))
            .andExpect(jsonPath("$.eventDate").value("2027-06-05"))
            .andExpect(jsonPath("$.eventNote").value("Please celebrate with us."));
        mockMvc.perform(delete("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/wishlist/share").header("Authorization", customerToken))
            .andExpect(status().isBadRequest());
    }

    @Test
    void guestsCanReportAndUndoGiftPurchasesMadeElsewhere() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(3);
        String customerToken = bearer(customer.token());
        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":3}"))
            .andExpect(status().isOk());
        MvcResult shareResult = mockMvc.perform(post("/api/wishlist/share")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn();
        String shareToken = objectMapper.readTree(shareResult.getResponse().getContentAsString())
            .get("token").asText();

        MvcResult purchaseResult = mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/purchased-elsewhere",
                shareToken,
                product.id()
            ).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":2}"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", containsString("no-store")))
            .andExpect(jsonPath("$.quantity").value(2))
            .andExpect(jsonPath("$.expiresAt").doesNotExist())
            .andReturn();
        String purchaseToken = objectMapper.readTree(purchaseResult.getResponse().getContentAsString())
            .get("token").asText();
        WishlistGiftReservation purchase = wishlistGiftReservationRepository
            .findAllByUserIdAndProductId(userId(customer), product.id()).get(0);
        assertThat(purchase.getTokenHash()).hasSize(64).isNotEqualTo(purchaseToken);
        assertThat(purchase.getQuantity()).isEqualTo(2);
        assertThat(purchase.isPurchased()).isTrue();
        assertThat(purchase.getOrderId()).isNull();

        mockMvc.perform(get("/api/wishlist").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].giftThankYouEntries.length()").value(1))
            .andExpect(jsonPath("$[0].giftThankYouEntries[0].id").value(purchase.getId()))
            .andExpect(jsonPath("$[0].giftThankYouEntries[0].quantity").value(2))
            .andExpect(jsonPath("$[0].giftThankYouEntries[0].thanked").value(false))
            .andExpect(jsonPath("$[0].giftThankYouEntries[0].tokenHash").doesNotExist());
        mockMvc.perform(put(
                "/api/wishlist/{productId}/gift-thank-you/{purchaseId}",
                product.id(),
                purchase.getId()
            ).header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"thanked\":true,\"note\":\"  Thank you for the lovely gift!  \"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftThankYouEntries[0].thanked").value(true))
            .andExpect(jsonPath("$.giftThankYouEntries[0].note").value("Thank you for the lovely gift!"));
        mockMvc.perform(put(
                "/api/wishlist/{productId}/gift-thank-you/{purchaseId}",
                product.id(),
                purchase.getId()
            ).header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"thanked\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftThankYouEntries[0].thanked").value(false))
            .andExpect(jsonPath("$.giftThankYouEntries[0].note").doesNotExist());
        mockMvc.perform(put(
                "/api/wishlist/{productId}/gift-thank-you/{purchaseId}",
                product.id(),
                purchase.getId()
            ).header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"thanked\":true,\"note\":\"" + "x".repeat(501) + "\"}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get(
                "/api/wishlist/registries/{registryId}/activity",
                purchase.getShareLink().getId()
            ).header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].action").value("THANK_YOU_UPDATED"))
            .andExpect(jsonPath("$[0].summary").value(containsString("awaiting thanks")))
            .andExpect(jsonPath("$[0].summary").value(org.hamcrest.Matchers.not(
                containsString("Thank you for the lovely gift")
            )));
        AuthResponseDTO unrelatedUser = registerCustomer();
        mockMvc.perform(put(
                "/api/wishlist/{productId}/gift-thank-you/{purchaseId}",
                product.id(),
                purchase.getId()
            ).param("registryId", Long.toString(purchase.getShareLink().getId()))
                .header("Authorization", bearer(unrelatedUser.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"thanked\":true}"))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/shared-wishlists/{token}", shareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftPurchasedQuantity").value(2))
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(1))
            .andExpect(jsonPath("$.items[0].buyerEmail").doesNotExist())
            .andExpect(jsonPath("$.items[0].giftThankYouEntries").doesNotExist());
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/purchased-elsewhere",
                shareToken,
                product.id()
            ).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":2}"))
            .andExpect(status().isConflict());
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.id()
            ).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}"))
            .andExpect(status().isOk());

        mockMvc.perform(delete(
                "/api/shared-wishlists/purchased-elsewhere/{purchaseToken}",
                purchaseToken
            ))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/shared-wishlists/{token}", shareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftPurchasedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(1))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(2));
    }

    @Test
    void ownersCanRemoveAnAnonymousPurchasedElsewhereReport() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(2);
        String customerToken = bearer(customer.token());
        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":2}"))
            .andExpect(status().isOk());
        String shareToken = objectMapper.readTree(mockMvc.perform(post("/api/wishlist/share")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).get("token").asText();
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/purchased-elsewhere",
                shareToken,
                product.id()
            ).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}"))
            .andExpect(status().isOk());

        MvcResult ownerWishlist = mockMvc.perform(get("/api/wishlist").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].giftPurchasedElsewhereReports.length()").value(1))
            .andExpect(jsonPath("$[0].giftPurchasedElsewhereReports[0].quantity").value(1))
            .andExpect(jsonPath("$[0].giftPurchasedElsewhereReports[0].reportedAt").isNotEmpty())
            .andExpect(jsonPath("$[0].giftPurchasedElsewhereReports[0].reporterEmail").doesNotExist())
            .andReturn();
        long reportId = objectMapper.readTree(ownerWishlist.getResponse().getContentAsString())
            .get(0).get("giftPurchasedElsewhereReports").get(0).get("id").asLong();

        mockMvc.perform(delete(
                "/api/wishlist/{productId}/purchased-elsewhere/{reportId}",
                product.id(),
                reportId
            ).header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftPurchasedQuantity").value(0))
            .andExpect(jsonPath("$.giftPurchasedElsewhereReports").isEmpty())
            .andExpect(jsonPath("$.giftRemainingQuantity").value(2));
        mockMvc.perform(get("/api/shared-wishlists/{token}", shareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftPurchasedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(2));
        mockMvc.perform(delete(
                "/api/wishlist/{productId}/purchased-elsewhere/{reportId}",
                product.id(),
                reportId
            ).header("Authorization", customerToken))
            .andExpect(status().isNotFound());
    }

    @Test
    void closedGiftRegistryBlocksNewReservationsButAllowsExistingClaimsAndReopening() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(4);
        String customerToken = bearer(customer.token());
        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":2}"))
            .andExpect(status().isOk());
        MvcResult shareResult = mockMvc.perform(post("/api/wishlist/share")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn();
        String shareToken = objectMapper.readTree(shareResult.getResponse().getContentAsString())
            .get("token").asText();
        MvcResult claimResult = mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":1}"))
            .andExpect(status().isOk())
            .andReturn();
        String claimToken = objectMapper.readTree(claimResult.getResponse().getContentAsString())
            .get("token").asText();

        mockMvc.perform(put("/api/wishlist/share/closed")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"closed\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(true))
            .andExpect(jsonPath("$.closed").value(true));
        mockMvc.perform(get("/api/shared-wishlists/{token}", shareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.closed").value(true))
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(1));
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":1}"))
            .andExpect(status().isConflict());
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/purchased-elsewhere",
                shareToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":1}"))
            .andExpect(status().isConflict());

        CreateOrderRequestDTO orderRequest = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.id(), 1)),
            createAddress(customer),
            null,
            null,
            null,
            null,
            List.of(claimToken)
        );
        mockMvc.perform(post("/api/orders")
                .header("Authorization", customerToken)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(orderRequest)))
            .andExpect(status().isCreated());
        assertThat(wishlistGiftReservationRepository.findAllByUserIdAndProductId(
            userId(customer),
            product.id()
        ).get(0).getOrderId()).isNotNull();

        mockMvc.perform(put("/api/wishlist/share/closed")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"closed\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.closed").value(false));
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":1}"))
            .andExpect(status().isOk());
    }

    @Test
    void adminsConfigureHoldDurationAndExpiredReservationsReturnToAvailability() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        String customerToken = bearer(customer.token());
        mockMvc.perform(get("/api/admin/gift-registry/settings"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/gift-registry/settings").header("Authorization", customerToken))
            .andExpect(status().isForbidden());

        String adminToken = bearer(createAdminToken());
        mockMvc.perform(get("/api/admin/gift-registry/settings").header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.reservationHoldHours").value(24));
        mockMvc.perform(put("/api/admin/gift-registry/settings")
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reservationHoldHours\":0}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/gift-registry/settings")
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reservationHoldHours\":1}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.reservationHoldHours").value(1));
        mockMvc.perform(put("/api/admin/gift-registry/settings")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reservationHoldHours\":2}"))
            .andExpect(status().isForbidden());

        ProductResponseDTO product = createProduct(4);
        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":2}"))
            .andExpect(status().isOk());
        MvcResult shareResult = mockMvc.perform(post("/api/wishlist/share")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn();
        String shareToken = objectMapper.readTree(shareResult.getResponse().getContentAsString())
            .get("token").asText();
        MvcResult reservationResult = mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":1}"))
            .andExpect(status().isOk())
            .andReturn();
        String reservationToken = objectMapper.readTree(
            reservationResult.getResponse().getContentAsString()
        ).get("token").asText();
        WishlistGiftReservation reservation = wishlistGiftReservationRepository
            .findAllByUserIdAndProductId(userId(customer), product.id()).get(0);
        assertThat(reservation.getExpiresAt())
            .isAfter(Instant.now().plus(Duration.ofMinutes(59)))
            .isBefore(Instant.now().plus(Duration.ofMinutes(61)));

        reservation.setExpiresAt(Instant.now().minusSeconds(1));
        wishlistGiftReservationRepository.saveAndFlush(reservation);
        mockMvc.perform(get("/api/shared-wishlists/{token}", shareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(2));
        giftReservationExpirationScheduler.expireReservations();
        assertThat(wishlistGiftReservationRepository.findAllByUserIdAndProductId(
            userId(customer),
            product.id()
        ).get(0).isActive()).isFalse();
        mockMvc.perform(get("/api/shared-wishlists/reservations/{token}", reservationToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.available").value(false))
            .andExpect(jsonPath("$.expired").value(true));

        CreateOrderRequestDTO expiredClaimOrder = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.id(), 1)),
            createAddress(customer),
            null,
            null,
            null,
            null,
            List.of(reservationToken)
        );
        mockMvc.perform(post("/api/orders")
                .header("Authorization", customerToken)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(expiredClaimOrder)))
            .andExpect(status().isConflict());
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":2}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.quantity").value(2));
    }

    @Test
    void giftReservationsAttachToOrdersAndReleaseWhenTheOrderIsCancelled() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct(4);
        ProductResponseDTO variant = productService.createVariant(product.id(), new ProductVariantRequestDTO(
            "WISHLIST-VARIANT-" + UUID.randomUUID(),
            "M",
            "Blue",
            new BigDecimal("19.99"),
            4
        ));
        String customerToken = bearer(customer.token());
        mockMvc.perform(post("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType("application/json")
                .content("{\"desiredQuantity\":3}"))
            .andExpect(status().isOk());
        MvcResult shareResult = mockMvc.perform(post("/api/wishlist/share").header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn();
        String shareToken = objectMapper.readTree(shareResult.getResponse().getContentAsString())
            .get("token").asText();
        MvcResult reservationResult = mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":2}"))
            .andExpect(status().isOk())
            .andReturn();
        String reservationToken = objectMapper.readTree(reservationResult.getResponse().getContentAsString())
            .get("token").asText();

        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(variant.id(), 2)),
            createAddress(customer),
            null,
            null,
            null,
            null,
            List.of(reservationToken)
        );
        MvcResult orderResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", customerToken)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("id").asLong();

        WishlistGiftReservation reservation = wishlistGiftReservationRepository
            .findAllByUserIdAndProductId(userId(customer), product.id()).get(0);
        assertThat(reservation.getOrderId()).isEqualTo(orderId);
        assertThat(reservation.isPurchased()).isFalse();
        mockMvc.perform(delete(
                "/api/wishlist/{productId}/purchased-elsewhere/{reportId}",
                product.id(),
                reservation.getId()
            ).header("Authorization", customerToken))
            .andExpect(status().isNotFound());
        assertThat(productService.getProductById(variant.id()).stockQuantity()).isEqualTo(2);
        MvcResult extraReservationResult = mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.id()
            ).contentType("application/json").content("{\"quantity\":1}"))
            .andExpect(status().isOk())
            .andReturn();
        String extraReservationToken = objectMapper.readTree(
            extraReservationResult.getResponse().getContentAsString()
        ).get("token").asText();
        ProductResponseDTO unrelatedProduct = createProduct(2);
        CreateOrderRequestDTO mismatchedRequest = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(unrelatedProduct.id(), 1)),
            createAddress(customer),
            null,
            null,
            null,
            null,
            List.of(extraReservationToken)
        );
        mockMvc.perform(post("/api/orders")
                .header("Authorization", customerToken)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mismatchedRequest)))
            .andExpect(status().isConflict());
        assertThat(productService.getProductById(unrelatedProduct.id()).stockQuantity()).isEqualTo(2);

        mockMvc.perform(delete("/api/shared-wishlists/reservations/{token}", reservationToken))
            .andExpect(status().isConflict());
        mockMvc.perform(delete("/api/wishlist/{id}/gift-reservation", product.id())
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftReservedQuantity").value(2));
        mockMvc.perform(delete("/api/wishlist/{id}", product.id()).header("Authorization", customerToken))
            .andExpect(status().isConflict());
        mockMvc.perform(get("/api/shared-wishlists/{token}", shareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(2))
            .andExpect(jsonPath("$.items[0].giftPurchasedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(1));

        mockMvc.perform(post("/api/orders/{id}/cancel", orderId).header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(reservation.isActive()).isFalse();
        assertThat(reservation.getOrderId()).isNull();
        assertThat(productService.getProductById(variant.id()).stockQuantity()).isEqualTo(4);
        mockMvc.perform(get("/api/shared-wishlists/{token}", shareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftPurchasedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(3));
    }

    @Test
    void multipleRegistriesKeepDuplicateProductsAndGiftProgressSeparate() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        User owner = userRepository.findByEmailIgnoreCase(customer.email()).orElseThrow();
        owner.setEmailVerified(true);
        String customerToken = bearer(customer.token());
        ProductResponseDTO product = createProduct(0);
        LocalDate reminderDate = LocalDate.now().plusDays(7);

        mockMvc.perform(post("/api/wishlist/{id}", product.id())
                .header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":3}"))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/stock-alert", product.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isOk());

        long defaultRegistryId = objectMapper.readTree(mockMvc.perform(get("/api/wishlist/registries")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).get(0).get("id").asLong();
        long secondRegistryId = objectMapper.readTree(mockMvc.perform(post("/api/wishlist/registries")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Graduation\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Graduation"))
            .andExpect(jsonPath("$.defaultRegistry").value(false))
            .andReturn().getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/wishlist/{id}", product.id())
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":2}"))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/share/event")
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventName\":\"Graduation day\",\"eventDate\":\"" + reminderDate + "\"}"))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/share/event")
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventName\":\"Default event\",\"eventDate\":\"" + reminderDate + "\"}"))
            .andExpect(status().isOk());

        String defaultShareToken = objectMapper.readTree(mockMvc.perform(post("/api/wishlist/share")
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).get("token").asText();
        String secondShareToken = objectMapper.readTree(mockMvc.perform(post("/api/wishlist/share")
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).get("token").asText();

        mockMvc.perform(get("/api/shared-wishlists/{token}", defaultShareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].giftDesiredQuantity").value(3))
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(0))
            .andExpect(jsonPath("$.eventName").value("Default event"));
        mockMvc.perform(get("/api/shared-wishlists/{token}", secondShareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].giftDesiredQuantity").value(2))
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(0))
            .andExpect(jsonPath("$.eventName").value("Graduation day"));

        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                secondShareToken,
                product.id()
            ).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}"))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/wishlist")
                .param("registryId", Long.toString(defaultRegistryId))
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].giftDesiredQuantity").value(3))
            .andExpect(jsonPath("$[0].giftReservedQuantity").value(0))
            .andExpect(jsonPath("$[0].notifyWhenAvailable").value(true));
        mockMvc.perform(get("/api/wishlist")
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].giftDesiredQuantity").value(2))
            .andExpect(jsonPath("$[0].giftReservedQuantity").value(1));

        mockMvc.perform(delete("/api/wishlist/{id}", product.id())
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/wishlist")
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/wishlist")
                .param("registryId", Long.toString(defaultRegistryId))
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1));
        assertThat(alertRepository.findByUserIdAndProductId(userId(customer), product.id())
            .orElseThrow().isActive()).isTrue();
        mockMvc.perform(post("/api/wishlist/{id}", product.id())
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.id())
                .param("registryId", Long.toString(secondRegistryId))
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":2}"))
            .andExpect(status().isOk());

        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/purchased-elsewhere",
                secondShareToken,
                product.id()
            ).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}"))
            .andExpect(status().isOk());
        assertThat(giftRegistryEventReminderService.queueDueReminders(
            LocalDate.now(),
            Instant.now()
        )).isEqualTo(2);
        var defaultRegistry = wishlistShareLinkRepository.findById(defaultRegistryId).orElseThrow();
        var secondRegistry = wishlistShareLinkRepository.findById(secondRegistryId).orElseThrow();
        var defaultReminder = outboxRepository.findByEventKey(
            "gift-registry-event-reminder:" + defaultRegistryId + ":" + reminderDate + ":"
                + defaultRegistry.getEventReminderGeneration()
        ).orElseThrow();
        var secondReminder = outboxRepository.findByEventKey(
            "gift-registry-event-reminder:" + secondRegistryId + ":" + reminderDate + ":"
                + secondRegistry.getEventReminderGeneration()
        ).orElseThrow();
        assertThat(defaultReminder.getBodyText()).contains("3 requested gift(s) remain unpurchased");
        assertThat(secondReminder.getBodyText()).contains("1 requested gift(s) remain unpurchased");
    }

    @Test
    void registryCoManagersMustAcceptInvitationsAndAreLimitedToTheirRegistry() throws Exception {
        AuthResponseDTO owner = registerCustomer();
        AuthResponseDTO coManager = registerCustomer();
        AuthResponseDTO unrelatedUser = registerCustomer();
        ProductResponseDTO product = createProduct(0);
        String ownerToken = bearer(owner.token());
        String coManagerToken = bearer(coManager.token());
        String registryResponse = mockMvc.perform(post("/api/wishlist/registries")
                .header("Authorization", ownerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Birthday\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        long registryId = objectMapper.readTree(registryResponse).get("id").asLong();
        long unrelatedRegistryId = objectMapper.readTree(mockMvc.perform(post("/api/wishlist/registries")
                .header("Authorization", bearer(unrelatedUser.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Unrelated\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/wishlist/registries/{registryId}/collaborators", registryId)
                .header("Authorization", ownerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + coManager.email() + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PENDING"));
        MvcResult invitationResult = mockMvc.perform(get("/api/wishlist/collaborator-invitations")
                .header("Authorization", coManagerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].registryName").value("Birthday"))
            .andReturn();
        long invitationId = objectMapper.readTree(
            invitationResult.getResponse().getContentAsString()
        ).get(0).get("id").asLong();

        mockMvc.perform(get("/api/wishlist")
                .param("registryId", Long.toString(registryId))
                .header("Authorization", coManagerToken))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/wishlist/collaborator-invitations/{id}/accept", invitationId)
                .header("Authorization", coManagerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.owner").value(false));
        mockMvc.perform(get("/api/wishlist/registries")
                .header("Authorization", coManagerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(registryId))
            .andExpect(jsonPath("$[0].owner").value(false));

        mockMvc.perform(get("/api/wishlist")
                .param("registryId", Long.toString(unrelatedRegistryId))
                .header("Authorization", coManagerToken))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/wishlist/{productId}", product.id())
                .param("registryId", Long.toString(registryId))
                .header("Authorization", coManagerToken))
            .andExpect(status().isOk());
        assertThat(wishlistItemRepository.findByRegistryIdAndProductId(registryId, product.id())
            .orElseThrow().getUser().getId()).isEqualTo(userId(owner));
        mockMvc.perform(put("/api/wishlist/{productId}/gift-quantity", product.id())
                .param("registryId", Long.toString(registryId))
                .header("Authorization", coManagerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":3}"))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/share/event")
                .param("registryId", Long.toString(registryId))
                .header("Authorization", coManagerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"eventName":"Birthday","eventNote":"Private event note"}
                    """))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/wishlist/registries/{registryId}/activity", registryId)
                .header("Authorization", bearer(unrelatedUser.token())))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/wishlist/registries/{registryId}/activity", registryId)
                .header("Authorization", coManagerToken))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", containsString("no-store")))
            .andExpect(jsonPath("$[0].actorName").value(coManager.email()))
            .andExpect(jsonPath("$[0].action").value("EVENT_DETAILS_UPDATED"))
            .andExpect(jsonPath("$[1].action").value("GIFT_QUANTITY_UPDATED"))
            .andExpect(jsonPath("$[2].action").value("ITEM_ADDED"))
            .andExpect(jsonPath("$[0].summary").value(containsString("event details")))
            .andExpect(jsonPath("$[0].summary").value(org.hamcrest.Matchers.not(
                containsString("Private event note")
            )));
        mockMvc.perform(get("/api/wishlist/registries/{registryId}/activity", registryId)
                .header("Authorization", ownerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(3));
        MvcResult registryShareResult = mockMvc.perform(post("/api/wishlist/share")
                .param("registryId", Long.toString(registryId))
                .header("Authorization", ownerToken))
            .andExpect(status().isOk())
            .andReturn();
        String registryShareToken = objectMapper.readTree(
            registryShareResult.getResponse().getContentAsString()
        ).get("token").asText();
        mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/purchased-elsewhere",
                registryShareToken,
                product.id()
            ).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}"))
            .andExpect(status().isOk());
        long purchasedGiftId = wishlistGiftReservationRepository
            .findAllByRegistryIdAndProductId(registryId, product.id()).stream()
            .filter(WishlistGiftReservation::isPurchased)
            .findFirst().orElseThrow().getId();
        mockMvc.perform(put(
                "/api/wishlist/{productId}/gift-thank-you/{purchaseId}",
                product.id(),
                purchasedGiftId
            ).param("registryId", Long.toString(registryId))
                .header("Authorization", coManagerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"thanked\":true,\"note\":\"Co-manager note\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.giftThankYouEntries[0].thanked").value(true))
            .andExpect(jsonPath("$.giftThankYouEntries[0].note").value("Co-manager note"));
        mockMvc.perform(put("/api/wishlist/{productId}/stock-alert", product.id())
                .param("registryId", Long.toString(registryId))
                .header("Authorization", coManagerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notifyWhenAvailable\":true}"))
            .andExpect(status().isForbidden());

        mockMvc.perform(delete(
                "/api/wishlist/registries/{registryId}/collaborators/{userId}",
                registryId,
                userId(coManager)
            ).header("Authorization", ownerToken))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/wishlist")
                .param("registryId", Long.toString(registryId))
                .header("Authorization", coManagerToken))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/wishlist/registries/{registryId}/activity", registryId)
                .header("Authorization", coManagerToken))
            .andExpect(status().isNotFound());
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

    private void updatePrice(ProductResponseDTO product, String price) {
        productService.updateProduct(product.id(), new ProductRequestDTO(
            product.sku(),
            product.name(),
            new BigDecimal(price),
            product.stockQuantity()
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

    private String createAdminToken() {
        User admin = new User();
        admin.setEmail("wishlist-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("unused-test-password-hash");
        admin.setRole(Role.ADMIN);
        return jwtService.generateToken(userRepository.saveAndFlush(admin));
    }

    private String alertKey(StockAlertSubscription subscription) {
        return "stock-alert:" + subscription.getId() + ":"
            + subscription.getNotificationGeneration();
    }

    private String priceDropAlertKey(PriceDropAlertSubscription subscription) {
        return "price-drop:" + subscription.getId() + ":" + subscription.getNotificationGeneration();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
