package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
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
    @Autowired OrderRepository orderRepository;
    @Autowired NotificationOutboxRepository notificationOutboxRepository;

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
        assertThat(notificationOutboxRepository.findByEventKey(
            "payment:" + payment.getId() + ":SUCCEEDED"
        )).isPresent();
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
                  "currency": "usd",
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
                  "currency": "usd",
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
