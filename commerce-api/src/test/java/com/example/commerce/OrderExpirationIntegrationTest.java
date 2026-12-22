package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderActivityRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.service.NotificationOutboxService;
import com.example.commerce.service.OrderCancellationFinalizer;
import com.example.commerce.service.OrderActivityService;
import com.example.commerce.service.PaymentProvider;
import com.example.commerce.service.ProductService;
import com.example.commerce.service.UnpaidOrderExpirationProcessor;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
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
    "app.payment.provider=mock",
    "spring.datasource.url=jdbc:h2:mem:order_expiration_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class OrderExpirationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper objectMapper;
    @Autowired private ProductService productService;
    @Autowired private OrderRepository orderRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private NotificationOutboxRepository outboxRepository;
    @Autowired private UnpaidOrderExpirationProcessor expirationProcessor;
    @Autowired private OrderCancellationFinalizer cancellationFinalizer;
    @Autowired private NotificationOutboxService outboxService;
    @Autowired private OrderActivityService activityService;
    @Autowired private OrderActivityRepository activities;

    @Test
    void shouldExpireUnpaidOrderRestoreStockAndNotifyCustomerIdempotently() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct();
        OrderResponseDTO order = createOrder(customer, product.id());
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(1);

        assertThat(expirationProcessor.expireIfOverdue(
            order.id(),
            Instant.now().plus(Duration.ofDays(2))
        )).isTrue();

        assertThat(orderRepository.findById(order.id()).orElseThrow().getStatus())
            .isEqualTo(OrderStatus.CANCELLED);
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(2);
        assertThat(outboxRepository.findByEventKey("order:" + order.id() + ":CANCELLED")).isPresent();

        assertThat(expirationProcessor.expireIfOverdue(
            order.id(),
            Instant.now().plus(Duration.ofDays(3))
        )).isFalse();
        var events = activities.findByOrderIdOrderByIdAsc(order.id(),
            org.springframework.data.domain.PageRequest.of(0, 20)).getContent();
        assertThat(events).extracting(event -> event.getStatus()).containsExactly("CREATED", "CANCELLED");
        assertThat(events.get(1).getActor()).isNull();
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(2);
    }

    @Test
    void shouldExpirePendingProviderSessionBeforeReleasingItsInventory() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct();
        OrderResponseDTO orderResponse = createOrder(customer, product.id());
        var order = orderRepository.findById(orderResponse.id()).orElseThrow();
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setPaymentMethod("STRIPE");
        payment.setProviderReference("cs_pending_" + UUID.randomUUID());
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        paymentRepository.saveAndFlush(payment);

        PaymentProvider openSessionProvider = new PaymentProvider() {
            @Override
            public PaymentResult createCheckoutSession(CheckoutRequest request) {
                throw new UnsupportedOperationException("Not used by this test");
            }

            @Override
            public boolean expireCheckoutSession(String providerReference) {
                return false;
            }

            @Override
            public RefundResult createRefund(RefundRequest request) {
                throw new UnsupportedOperationException("Not used by this test");
            }
        };
        UnpaidOrderExpirationProcessor safeProcessor = new UnpaidOrderExpirationProcessor(
            orderRepository,
            paymentRepository,
            openSessionProvider,
            cancellationFinalizer,
            outboxService,
            activityService,
            Duration.ofHours(24)
        );

        assertThat(safeProcessor.expireIfOverdue(
            order.getId(),
            Instant.now().plus(Duration.ofDays(2))
        )).isFalse();
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
            .isEqualTo(OrderStatus.CONFIRMED);
        assertThat(paymentRepository.findById(payment.getId()).orElseThrow().getStatus())
            .isEqualTo(PaymentStatus.PENDING);
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(1);

        assertThat(expirationProcessor.expireIfOverdue(
            order.getId(),
            Instant.now().plus(Duration.ofDays(2))
        )).isTrue();
        assertThat(paymentRepository.findById(payment.getId()).orElseThrow().getStatus())
            .isEqualTo(PaymentStatus.FAILED);
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(2);
        assertThat(outboxRepository.findByEventKey("payment:" + payment.getId() + ":FAILED")).isPresent();
    }

    @Test
    void shouldNotExpireAnOrderWithSuccessfulPayment() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = createProduct();
        OrderResponseDTO orderResponse = createOrder(customer, product.id());
        var order = orderRepository.findById(orderResponse.id()).orElseThrow();
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setPaymentMethod("STRIPE");
        payment.setProviderReference("cs_paid_" + UUID.randomUUID());
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        paymentRepository.saveAndFlush(payment);

        assertThat(expirationProcessor.expireIfOverdue(
            order.getId(),
            Instant.now().plus(Duration.ofDays(2))
        )).isFalse();
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
            .isEqualTo(OrderStatus.CONFIRMED);
        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(1);
    }

    private ProductResponseDTO createProduct() {
        return productService.createProduct(new ProductRequestDTO(
            "EXPIRE-" + UUID.randomUUID(),
            "Expiring order item",
            new BigDecimal("24.00"),
            2
        ));
    }

    private OrderResponseDTO createOrder(AuthResponseDTO customer, Long productId) throws Exception {
        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(productId, 1)),
            createAddress(customer)
        );
        MvcResult result = mockMvc.perform(post("/api/orders")
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), OrderResponseDTO.class);
    }

    private AuthResponseDTO registerCustomer() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "expire-" + UUID.randomUUID() + "@example.com",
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

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
