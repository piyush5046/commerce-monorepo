package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentRefund;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.RefundStatus;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.PaymentRefundRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.repository.WishlistGiftReservationRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.PaymentProvider;
import com.stripe.Stripe;
import com.stripe.net.Webhook;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.mockito.ArgumentCaptor;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import tools.jackson.databind.ObjectMapper;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "app.payment.provider=mock",
    "app.stripe.webhook-secret=test_webhook_secret",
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
    @Autowired PaymentRefundRepository paymentRefundRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired NotificationOutboxRepository notificationOutboxRepository;
    @Autowired UserRepository userRepository;
    @Autowired WishlistGiftReservationRepository wishlistGiftReservationRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean PaymentProvider paymentProvider;

    @Test
    void reconcilesLegacyCurrencyOnceAndUsesSnapshotForPaymentsAndRefunds() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = new Product();
        product.setSku("CURRENCY-" + UUID.randomUUID());
        product.setName("Currency test");
        product.setPrice(new BigDecimal("30.00"));
        product.setStockQuantity(2);
        product = productRepository.saveAndFlush(product);
        OrderResponseDTO created = createOrder(customer, product.getId());
        assertThat(created.currency()).isEqualTo("USD");
        Order order = orderRepository.findById(created.id()).orElseThrow();
        order.setCurrency(null);
        orderRepository.saveAndFlush(order);

        User admin = new User();
        admin.setEmail("currency-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("unused");
        admin.setRole(Role.ADMIN);
        admin = userRepository.saveAndFlush(admin);
        String adminToken = "Bearer " + jwtService.generateToken(admin);
        String path = "/api/admin/orders/{id}/currency";
        String body = "{\"currency\":\"eur\",\"evidence\":\"Stripe records verified\",\"confirmed\":true}";
        mockMvc.perform(put(path, order.getId()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(put(path, order.getId()).header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        mockMvc.perform(put(path, order.getId()).header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currency\":\"JPY\",\"evidence\":\"verified\",\"confirmed\":true}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put(path, order.getId()).header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currency\":\"EUR\",\"evidence\":\"verified\",\"confirmed\":false}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/orders/{id}/payments", order.getId())
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isConflict());
        mockMvc.perform(put(path, order.getId()).header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("EUR"));
        orderRepository.flush();
        var audit = jdbc.queryForMap("select currency_reconciled_by, currency_reconciled_at, "
            + "currency_reconciliation_note from orders where id = ?", order.getId());
        assertThat(audit.get("CURRENCY_RECONCILED_BY")).isEqualTo(admin.getEmail());
        assertThat(audit.get("CURRENCY_RECONCILED_AT")).isNotNull();
        assertThat(audit.get("CURRENCY_RECONCILIATION_NOTE")).isEqualTo("Stripe records verified");
        mockMvc.perform(put(path, order.getId()).header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isConflict());
        mockMvc.perform(post("/api/orders/{id}/payments", order.getId())
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk());
        var checkout = ArgumentCaptor.forClass(PaymentProvider.CheckoutRequest.class);
        verify(paymentProvider).createCheckoutSession(checkout.capture());
        assertThat(checkout.getValue().currency()).isEqualTo("eur");
        order.setCurrency(null);
        orderRepository.saveAndFlush(order);
        mockMvc.perform(post("/api/orders/{id}/cancel", order.getId())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isConflict());
        verify(paymentProvider, never()).createRefund(org.mockito.ArgumentMatchers.any());
        order.setCurrency("EUR");
        orderRepository.saveAndFlush(order);
        mockMvc.perform(post("/api/orders/{id}/cancel", order.getId())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk());
        var refund = ArgumentCaptor.forClass(PaymentProvider.RefundRequest.class);
        verify(paymentProvider).createRefund(refund.capture());
        assertThat(refund.getValue().currency()).isEqualTo("eur");
    }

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

        Payment payment = paymentRepository.findByIdempotencyKey(paymentKey).orElseThrow();
        mockMvc.perform(get("/api/orders/{id}/activity", order.id())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events.length()").value(2))
            .andExpect(jsonPath("$.events[1].category").value("PAYMENT"))
            .andExpect(jsonPath("$.events[1].status").value("SUCCEEDED"));
        assertThat(notificationOutboxRepository.findByEventKey(
            "payment:" + payment.getId() + ":SUCCEEDED"
        )).isPresent();
    }

    @Test
    void successfulPaymentMarksAttachedGiftReservationsPurchasedWithoutExposingTheBuyer() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = new Product();
        product.setSku("GIFT-PAY-" + UUID.randomUUID());
        product.setName("Registry gift");
        product.setPrice(new BigDecimal("30.00"));
        product.setStockQuantity(4);
        product = productRepository.saveAndFlush(product);

        mockMvc.perform(post("/api/wishlist/{id}", product.getId())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/wishlist/{id}/gift-quantity", product.getId())
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"desiredQuantity\":2}"))
            .andExpect(status().isOk());
        MvcResult shareResult = mockMvc.perform(post("/api/wishlist/share")
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andReturn();
        String shareToken = objectMapper.readTree(shareResult.getResponse().getContentAsString())
            .get("token").asText();
        MvcResult reservationResult = mockMvc.perform(post(
                "/api/shared-wishlists/{token}/products/{productId}/reservation",
                shareToken,
                product.getId()
            ).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":2}"))
            .andExpect(status().isOk())
            .andReturn();
        String reservationToken = objectMapper.readTree(reservationResult.getResponse().getContentAsString())
            .get("token").asText();

        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.getId(), 2)),
            createAddress(customer),
            null,
            null,
            null,
            null,
            List.of(reservationToken)
        );
        MvcResult orderResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("id").asLong();

        var reservation = wishlistGiftReservationRepository.findAll().get(0);
        String giftNotificationKey = "gift-registry-purchase:" + orderId + ":" + reservation.getShareLink().getId();
        assertThat(notificationOutboxRepository.findByEventKey(giftNotificationKey)).isEmpty();
        assertThat(reservation.getOrderId()).isEqualTo(orderId);
        assertThat(reservation.isPurchased()).isFalse();
        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_FAILURE\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("FAILED"));
        assertThat(notificationOutboxRepository.findByEventKey(giftNotificationKey)).isEmpty();
        assertThat(reservation.isPurchased()).isFalse();
        String paymentKey = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", paymentKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));
        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", paymentKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        assertThat(reservation.getOrderId()).isEqualTo(orderId);
        assertThat(reservation.isActive()).isTrue();
        assertThat(reservation.isPurchased()).isTrue();
        mockMvc.perform(get("/api/shared-wishlists/{token}", shareToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].giftReservedQuantity").value(0))
            .andExpect(jsonPath("$.items[0].giftPurchasedQuantity").value(2))
            .andExpect(jsonPath("$.items[0].giftRemainingQuantity").value(0))
            .andExpect(jsonPath("$.items[0].buyerEmail").doesNotExist());
        mockMvc.perform(get("/api/wishlist").header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].giftPurchasedQuantity").value(2))
            .andExpect(jsonPath("$[0].giftRemainingQuantity").value(0))
            .andExpect(jsonPath("$[0].giftThankYouEntries.length()").value(1))
            .andExpect(jsonPath("$[0].giftThankYouEntries[0].quantity").value(2))
            .andExpect(jsonPath("$[0].giftThankYouEntries[0].thanked").value(false));
        var notification = notificationOutboxRepository.findByEventKey(giftNotificationKey).orElseThrow();
        assertThat(notification.getRecipientEmail()).isEqualTo(customer.email());
        assertThat(notification.getBodyText())
            .contains("Someone purchased 2 gift(s) from your registry.")
            .contains("Registry progress: 2 of 2 desired gifts purchased; 0 reserved; 0 remaining.")
            .contains("The buyer's identity remains private.")
            .doesNotContain(customer.email());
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

        Payment failedPayment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.id())
            .orElseThrow();
        assertThat(notificationOutboxRepository.findByEventKey(
            "payment:" + failedPayment.getId() + ":FAILED"
        )).isPresent();

        mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        assertThat(paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.id()).get().getStatus())
            .isEqualTo(PaymentStatus.SUCCEEDED);
    }

    @Test
    void shouldRefundPaidOrderOnCancellationAndKeepCancellationIdempotent() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = new Product();
        product.setSku("REFUND-SKU-" + System.nanoTime());
        product.setName("Refund Item");
        product.setPrice(new BigDecimal("24.00"));
        product.setStockQuantity(3);
        product = productRepository.saveAndFlush(product);

        OrderResponseDTO order = createOrder(customer, product.getId());
        mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"MOCK_SUCCESS\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        String cancelPath = "/api/orders/{id}/cancel";
        mockMvc.perform(post(cancelPath, order.id())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"));

        Payment refundedPayment = paymentRepository
            .findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.id())
            .orElseThrow();
        assertThat(refundedPayment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(refundedPayment.getRefundReference()).isNotBlank();
        assertThat(notificationOutboxRepository.findByEventKey(
            "payment:" + refundedPayment.getId() + ":REFUNDED"
        )).isPresent();

        mockMvc.perform(post(cancelPath, order.id())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"));
        mockMvc.perform(get("/api/products/{id}", product.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stockQuantity").value(3));
    }

    @Test
    void shouldNotCancelOrderWhilePaymentIsPending() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = new Product();
        product.setSku("PENDING-CANCEL-SKU-" + System.nanoTime());
        product.setName("Pending Payment Item");
        product.setPrice(new BigDecimal("18.00"));
        product.setStockQuantity(2);
        product = productRepository.saveAndFlush(product);

        OrderResponseDTO orderResponse = createOrder(customer, product.getId());
        Order order = orderRepository.findById(orderResponse.id()).orElseThrow();
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setPaymentMethod("STRIPE");
        payment.setProviderReference("cs_pending_" + UUID.randomUUID());
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        paymentRepository.saveAndFlush(payment);

        mockMvc.perform(post("/api/orders/{id}/cancel", order.getId())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isConflict());
        mockMvc.perform(get("/api/products/{id}", product.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stockQuantity").value(1));
    }

    @Test
    void shouldAcceptSignedStripeWebhookAndProcessItIdempotently() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = new Product();
        product.setSku("STRIPE-PAY-SKU-" + System.nanoTime());
        product.setName("Stripe Payment Item");
        product.setPrice(new BigDecimal("30.00"));
        product.setStockQuantity(4);
        product = productRepository.saveAndFlush(product);

        OrderResponseDTO orderResponse = createOrder(customer, product.getId());
        Order order = orderRepository.findById(orderResponse.id()).orElseThrow();
        String sessionId = "cs_test_" + UUID.randomUUID().toString().replace("-", "");
        order.setCurrency("EUR");
        orderRepository.saveAndFlush(order);
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(new BigDecimal("30.00"));
        payment.setStatus(PaymentStatus.PENDING);
        payment.setPaymentMethod("STRIPE");
        payment.setProviderReference(sessionId);
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        paymentRepository.saveAndFlush(payment);

        String payload = """
            {
              "id": "evt_test_payment",
              "object": "event",
              "api_version": "%s",
              "created": 1700000000,
              "data": {
                "object": {
                  "id": "%s",
                  "object": "checkout.session",
                  "amount_total": 3000,
                  "client_reference_id": "%d",
                  "currency": "eur",
                  "payment_intent": "pi_test_refund",
                  "payment_status": "paid"
                }
              },
              "livemode": false,
              "pending_webhooks": 1,
              "type": "checkout.session.completed"
            }
            """.formatted(Stripe.API_VERSION, sessionId, order.getId());
        String signature = Webhook.Signature.generateSignatureHeader(
            payload,
            "test_webhook_secret",
            Instant.now().getEpochSecond()
        );

        String wrongCurrency = payload.replace("\"currency\": \"eur\"", "\"currency\": \"usd\"");
        String wrongSignature = Webhook.Signature.generateSignatureHeader(
            wrongCurrency, "test_webhook_secret", Instant.now().getEpochSecond());
        mockMvc.perform(post("/api/payments/webhook").header("Stripe-Signature", wrongSignature)
                .contentType(MediaType.APPLICATION_JSON).content(wrongCurrency))
            .andExpect(status().isBadRequest());
        order.setCurrency(null);
        orderRepository.saveAndFlush(order);
        mockMvc.perform(post("/api/payments/webhook").header("Stripe-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isBadRequest());
        order.setCurrency("EUR");
        orderRepository.saveAndFlush(order);

        mockMvc.perform(post("/api/payments/webhook")
                .header("Stripe-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk());

        assertThat(paymentRepository.findByProviderReference(sessionId).orElseThrow().getStatus())
            .isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(paymentRepository.findByProviderReference(sessionId).orElseThrow()
            .getPaymentIntentReference()).isEqualTo("pi_test_refund");

        mockMvc.perform(post("/api/payments/webhook")
                .header("Stripe-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk());
        assertThat(paymentRepository.findByProviderReference(sessionId).orElseThrow().getStatus())
            .isEqualTo(PaymentStatus.SUCCEEDED);

        String mismatchedPayload = payload.replace("\"amount_total\": 3000", "\"amount_total\": 3500");
        String mismatchedSignature = Webhook.Signature.generateSignatureHeader(
            mismatchedPayload,
            "test_webhook_secret",
            Instant.now().getEpochSecond()
        );
        mockMvc.perform(post("/api/payments/webhook")
                .header("Stripe-Signature", mismatchedSignature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mismatchedPayload))
            .andExpect(status().isBadRequest());

        Payment paymentAwaitingRefund = paymentRepository.findByProviderReference(sessionId).orElseThrow();
        paymentAwaitingRefund.setStatus(PaymentStatus.REFUND_PENDING);
        paymentAwaitingRefund.setRefundReference("re_test_refund");
        paymentRepository.saveAndFlush(paymentAwaitingRefund);
        PaymentRefund refund = new PaymentRefund();
        refund.setPayment(paymentAwaitingRefund);
        refund.setAmount(paymentAwaitingRefund.getAmount());
        refund.setStatus(RefundStatus.PENDING);
        refund.setProviderReference("re_test_refund");
        paymentRefundRepository.saveAndFlush(refund);

        String refundPayload = """
            {
              "id": "evt_test_refund",
              "object": "event",
              "api_version": "%s",
              "created": 1700000001,
              "data": {
                "object": {
                  "id": "re_test_refund",
                  "object": "refund",
                  "amount": 3000,
                  "currency": "eur",
                  "payment_intent": "pi_test_refund",
                  "status": "succeeded"
                }
              },
              "livemode": false,
              "pending_webhooks": 1,
              "type": "refund.updated"
            }
            """.formatted(Stripe.API_VERSION);
        String refundSignature = Webhook.Signature.generateSignatureHeader(
            refundPayload,
            "test_webhook_secret",
            Instant.now().getEpochSecond()
        );
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/api/payments/webhook")
                    .header("Stripe-Signature", refundSignature)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(refundPayload))
                .andExpect(status().isOk());
        }
        assertThat(paymentRepository.findByProviderReference(sessionId).orElseThrow().getStatus())
            .isEqualTo(PaymentStatus.REFUNDED);
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
            .isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    void shouldCancelAndRestoreStockWhenStripeCheckoutSessionExpires() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = new Product();
        product.setSku("EXPIRED-SESSION-" + UUID.randomUUID());
        product.setName("Expired Checkout Item");
        product.setPrice(new BigDecimal("30.00"));
        product.setStockQuantity(4);
        product = productRepository.saveAndFlush(product);

        OrderResponseDTO orderResponse = createOrder(customer, product.getId());
        Order order = orderRepository.findById(orderResponse.id()).orElseThrow();
        String sessionId = "cs_expired_" + UUID.randomUUID().toString().replace("-", "");
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setPaymentMethod("STRIPE");
        payment.setProviderReference(sessionId);
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        paymentRepository.saveAndFlush(payment);

        String payload = """
            {
              "id": "evt_expired_checkout",
              "object": "event",
              "api_version": "%s",
              "created": 1700000000,
              "data": {
                "object": {
                  "id": "%s",
                  "object": "checkout.session",
                  "amount_total": 3000,
                  "client_reference_id": "%d",
                  "currency": "usd",
                  "payment_status": "unpaid",
                  "status": "expired"
                }
              },
              "livemode": false,
              "pending_webhooks": 1,
              "type": "checkout.session.expired"
            }
            """.formatted(Stripe.API_VERSION, sessionId, order.getId());
        String signature = Webhook.Signature.generateSignatureHeader(
            payload,
            "test_webhook_secret",
            Instant.now().getEpochSecond()
        );

        mockMvc.perform(post("/api/payments/webhook")
                .header("Stripe-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk());

        assertThat(paymentRepository.findByProviderReference(sessionId).orElseThrow().getStatus())
            .isEqualTo(PaymentStatus.FAILED);
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
            .isEqualTo(OrderStatus.CANCELLED);
        mockMvc.perform(get("/api/products/{id}", product.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stockQuantity").value(4));
        assertThat(notificationOutboxRepository.findByEventKey(
            "payment:" + payment.getId() + ":FAILED"
        )).isPresent();
    }

    @Test
    void shouldRejectStripeWebhookWithInvalidSignature() throws Exception {
        mockMvc.perform(post("/api/payments/webhook")
                .header("Stripe-Signature", "t=1,v1=invalid")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest());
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
