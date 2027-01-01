package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentRefund;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.RefundStatus;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderReturnRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.PaymentRefundRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.ReturnSlaEscalationService;
import com.stripe.Stripe;
import com.stripe.net.Webhook;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "app.payment.provider=mock",
    "app.stripe.webhook-secret=test_webhook_secret",
    "spring.datasource.url=jdbc:h2:mem:return_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class ReturnRequestIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired jakarta.persistence.EntityManager entityManager;
    @Autowired ObjectMapper objectMapper;
    @Autowired ProductRepository productRepository;
    @Autowired StockAlertSubscriptionRepository stockAlertSubscriptionRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired PaymentRefundRepository paymentRefundRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired OrderReturnRepository returnRepository;
    @Autowired NotificationOutboxRepository notificationOutboxRepository;
    @Autowired UserRepository userRepository;
    @Autowired JwtService jwtService;
    @Autowired InventoryMovementRepository movements;
    @Autowired ReturnSlaEscalationService returnSlaEscalationService;

    @Test
    void guestCanRequestAndTrackPartialReturnUsingOnlyTheirOrderToken() throws Exception {
        Product product = createProduct();
        String token = UUID.randomUUID().toString();
        long orderId = createGuestOrder(product, token);
        long itemId = orderRepository.findById(orderId).orElseThrow().getItems().getFirst().getId();
        String request = """
            {"reason":"Damaged","items":[{"orderItemId":%d,"quantity":1}]}
            """.formatted(itemId);

        mockMvc.perform(post("/api/guest-orders/returns")
                .header("X-Guest-Order-Token", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/guest-orders/returns")
                .contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/guest-orders/returns")
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Damaged\",\"items\":[{\"orderItemId\":" + itemId + ",\"quantity\":2}]}"))
            .andExpect(status().isConflict());

        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .header("X-Guest-Order-Token", token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"paymentMethod\":\"STRIPE\"}"))
            .andExpect(status().isOk());
        String admin = bearer(createAdminToken());
        mockMvc.perform(patch("/api/orders/{id}/status", orderId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SHIPPED\",\"carrier\":\"UPS\",\"trackingNumber\":\"123\"}"))
            .andExpect(status().isOk());
        mockMvc.perform(patch("/api/orders/{id}/status", orderId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}"))
            .andExpect(status().isOk());

        MvcResult submitted = mockMvc.perform(post("/api/guest-orders/returns")
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("REQUESTED"))
            .andExpect(jsonPath("$.items[0].quantity").value(1))
            .andReturn();
        long returnId = objectMapper.readTree(submitted.getResponse().getContentAsString()).get("id").asLong();
        assertThat(notificationOutboxRepository.findByEventKey("return:" + returnId + ":REQUESTED")
            .orElseThrow().getRecipientEmail()).isEqualTo("guest-return@example.com");
        mockMvc.perform(post("/api/guest-orders/returns")
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Damaged\",\"items\":[{\"orderItemId\":" + itemId + ",\"quantity\":2}]}"))
            .andExpect(status().isConflict());
        mockMvc.perform(get("/api/guest-orders").param("token", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.order.returnRequests[0].status").value("REQUESTED"));

        String tracking = "{\"carrier\":\"UPS\",\"trackingNumber\":\"1ZRETURN123\"}";
        mockMvc.perform(post("/api/guest-orders/returns/{id}/tracking", returnId)
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(tracking))
            .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/orders/{id}/returns/{returnId}", orderId, returnId)
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
            .andExpect(status().isOk());

        String otherToken = UUID.randomUUID().toString();
        long otherId = createGuestOrder(createProduct(), otherToken);
        Order otherOrder = orderRepository.findById(otherId).orElseThrow();
        otherOrder.setStatus(com.example.commerce.entity.OrderStatus.DELIVERED);
        orderRepository.saveAndFlush(otherOrder);
        mockMvc.perform(post("/api/guest-orders/returns/{id}/tracking", returnId)
                .header("X-Guest-Order-Token", otherToken)
                .contentType(MediaType.APPLICATION_JSON).content(tracking))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/guest-orders/returns/{id}/tracking", returnId)
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(tracking))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("IN_TRANSIT"));
        mockMvc.perform(post("/api/orders/{id}/returns/{returnId}/confirm-receipt", orderId, returnId)
                .header("Authorization", admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RECEIVED"));
        mockMvc.perform(post("/api/orders/{id}/returns/{returnId}/receive", orderId, returnId)
                .header("Authorization", admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REFUNDED"))
            .andExpect(jsonPath("$.refundAmount").value(25.00));
    }

    @Test
    void guestReturnsEnforceTheReturnWindowAndRejectOtherOrdersItems() throws Exception {
        String token = UUID.randomUUID().toString();
        long orderId = createGuestOrder(createProduct(), token);
        String otherToken = UUID.randomUUID().toString();
        long otherId = createGuestOrder(createProduct(), otherToken);
        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setStatus(com.example.commerce.entity.OrderStatus.DELIVERED);
        order.setDeliveredAt(Instant.now().minus(9, ChronoUnit.DAYS));
        orderRepository.saveAndFlush(order);
        String request = "{\"reason\":\"Damaged\"}";
        mockMvc.perform(post("/api/guest-orders/returns")
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isConflict());
        order.setDeliveredAt(Instant.now());
        orderRepository.saveAndFlush(order);
        mockMvc.perform(post("/api/guest-orders/returns")
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isConflict());
        order.setStatus(com.example.commerce.entity.OrderStatus.CONFIRMED);
        orderRepository.saveAndFlush(order);
        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .header("X-Guest-Order-Token", token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"paymentMethod\":\"STRIPE\"}"))
            .andExpect(status().isOk());
        order.setStatus(com.example.commerce.entity.OrderStatus.DELIVERED);
        order.setDeliveredAt(Instant.now());
        orderRepository.saveAndFlush(order);
        long otherItem = orderRepository.findById(otherId).orElseThrow().getItems().getFirst().getId();
        mockMvc.perform(post("/api/guest-orders/returns")
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Damaged\",\"items\":[{\"orderItemId\":" + otherItem + ",\"quantity\":1}]}"))
            .andExpect(status().isConflict());
        assertThat(returnRepository.findByOrderIdOrderByRequestedAtDesc(orderId)).isEmpty();
    }

    @Test
    void shouldRestockAndRefundOnlyAfterInspectionAndKeepInspectionIdempotent() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = createProduct();
        OrderResponseDTO order = createPaidDeliveredOrder(customer, product);
        String adminToken = createAdminToken();

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"The item arrived damaged."}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("REQUESTED"));
        OrderReturn orderReturn = returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id()).get(0);
        assertThat(notificationOutboxRepository.findByEventKey(
            "return:" + orderReturn.getId() + ":REQUESTED"
        )).isPresent();
        assertStock(product.getId(), 1);

        mockMvc.perform(post("/api/orders/{id}/returns/receive", order.id())
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/orders/{id}/returns/tracking", order.id())
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"carrier":"UPS","trackingNumber":"1ZRETURN123"}
                    """))
            .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/orders/{id}/returns/tracking", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"carrier":"UPS","trackingNumber":"1ZRETURN123"}
                    """))
            .andExpect(status().isForbidden());
        assertStock(product.getId(), 1);

        mockMvc.perform(patch("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE","adminNote":"Approved for inspection."}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(notificationOutboxRepository.findByEventKey(
            "return:" + orderReturn.getId() + ":APPROVED"
        )).isPresent();
        mockMvc.perform(patch("/api/orders/{id}/returns/tracking", order.id())
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"carrier":"UPS","trackingNumber":"1ZRETURN123"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.returnCarrier").value("UPS"))
            .andExpect(jsonPath("$.returnTrackingNumber").value("1ZRETURN123"))
            .andExpect(jsonPath("$.returnTrackingUrl")
                .value("https://www.ups.com/track?tracknum=1ZRETURN123"));
        var trackingEmails = notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Return shipment tracking - " + order.orderNumber()))
            .toList();
        assertThat(trackingEmails).hasSize(1);
        assertThat(trackingEmails.get(0).getBodyText()).contains("Track your return: https://www.ups.com/track");
        mockMvc.perform(patch("/api/orders/{id}/returns/tracking", order.id())
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"carrier":"UPS","trackingNumber":"1ZRETURN123"}
                    """))
            .andExpect(status().isOk());
        assertThat(notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Return shipment tracking - " + order.orderNumber())))
            .hasSize(1);
        assertStock(product.getId(), 1);

        mockMvc.perform(post("/api/orders/{id}/returns/receive", order.id())
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REFUNDED"));
        assertStock(product.getId(), 2);
        var history = movements.findByProductId(product.getId(), PageRequest.of(0, 10, Sort.by("id"))).getContent();
        assertThat(history).hasSize(2);
        assertThat(history.get(0).getReason()).isEqualTo(InventoryMovementReason.ORDER_PLACED);
        assertThat(history.get(1).getReason()).isEqualTo(InventoryMovementReason.RETURN_RECEIVED);
        assertThat(history.get(1).getPreviousStock()).isEqualTo(1);
        assertThat(history.get(1).getNewStock()).isEqualTo(2);
        assertThat(history.get(1).getOrderId()).isEqualTo(order.id());
        assertThat(history.get(1).getActor()).isEqualTo(jwtService.parseClaims(adminToken).getSubject());
        assertThat(notificationOutboxRepository.findByEventKey(
            "return:" + orderReturn.getId() + ":RECEIVED"
        )).isPresent();
        var receivedEmail = notificationOutboxRepository.findByEventKey(
            "return:" + orderReturn.getId() + ":RECEIVED"
        ).orElseThrow();
        assertThat(receivedEmail.getBodyText()).contains("has arrived and is awaiting inspection");
        Payment refundedPayment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.id())
            .orElseThrow();
        assertThat(refundedPayment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(notificationOutboxRepository.findByEventKey(
            "payment:" + refundedPayment.getId() + ":REFUNDED"
        )).isPresent();

        mockMvc.perform(post("/api/orders/{id}/returns/receive", order.id())
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REFUNDED"));
        assertStock(product.getId(), 2);
        assertThat(movements.findByProductId(product.getId(), PageRequest.of(0, 10)).getTotalElements()).isEqualTo(2);
        assertThat(notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getEventKey().equals("return:" + orderReturn.getId() + ":RECEIVED")))
            .hasSize(1);
        mockMvc.perform(get("/api/orders/{id}", order.id())
                .header("Authorization", bearer(customer.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.returnRequest.status").value("REFUNDED"))
            .andExpect(jsonPath("$.returnRequest.returnCarrier").value("UPS"))
            .andExpect(jsonPath("$.returnRequest.returnTrackingNumber").value("1ZRETURN123"))
            .andExpect(jsonPath("$.returnRequest.returnTrackingUrl")
                .value("https://www.ups.com/track?tracknum=1ZRETURN123"));
        mockMvc.perform(get("/api/orders/{id}/activity", order.id())
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events.length()").value(10))
            .andExpect(jsonPath("$.events[0].status").value("CREATED"))
            .andExpect(jsonPath("$.events[1].status").value("SUCCEEDED"))
            .andExpect(jsonPath("$.events[2].status").value("SHIPPED"))
            .andExpect(jsonPath("$.events[3].status").value("DELIVERED"))
            .andExpect(jsonPath("$.events[4].status").value("REQUESTED"))
            .andExpect(jsonPath("$.events[4].actor").value(customer.email()))
            .andExpect(jsonPath("$.events[5].status").value("APPROVED"))
            .andExpect(jsonPath("$.events[6].status").value("TRACKING_UPDATED"))
            .andExpect(jsonPath("$.events[7].status").value("RECEIVED"))
            .andExpect(jsonPath("$.events[7].actor").value(jwtService.parseClaims(adminToken).getSubject()))
            .andExpect(jsonPath("$.events[8].category").value("PAYMENT"))
            .andExpect(jsonPath("$.events[8].status").value("REFUNDED"))
            .andExpect(jsonPath("$.events[8].actor").value(jwtService.parseClaims(adminToken).getSubject()))
            .andExpect(jsonPath("$.events[9].category").value("RETURN"))
            .andExpect(jsonPath("$.events[9].status").value("REFUNDED"));
        mockMvc.perform(get("/api/orders/{id}/activity", order.id())
                .header("Authorization", bearer(adminToken)).param("size", "2").param("page", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events[0].status").value("SHIPPED"))
            .andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    void shouldEnforceOwnershipAndTheEightDayReturnWindow() throws Exception {
        AuthResponseDTO owner = registerUser();
        AuthResponseDTO anotherCustomer = registerUser();
        Product product = createProduct();
        OrderResponseDTO orderResponse = createPaidDeliveredOrder(owner, product);
        Order order = orderRepository.findById(orderResponse.id()).orElseThrow();
        order.setDeliveredAt(Instant.now().minus(9, ChronoUnit.DAYS));
        orderRepository.saveAndFlush(order);

        mockMvc.perform(post("/api/orders/{id}/returns", order.getId())
                .header("Authorization", bearer(anotherCustomer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"I changed my mind."}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/orders/{id}/returns", order.getId())
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"I changed my mind."}
                    """))
            .andExpect(status().isConflict());
    }

    @Test
    void shouldRefundAndRestockOnlyTheSelectedReturnQuantity() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = createProduct();
        OrderResponseDTO order = createPaidDeliveredOrder(customer, product, 2);
        Long orderItemId = order.items().getFirst().id();

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"One item arrived damaged.","items":[null]}
                    """))
            .andExpect(status().isBadRequest());
        assertThat(returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id())).isEmpty();

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"One item arrived damaged.","items":[{"orderItemId":%d,"quantity":3}]}
                    """.formatted(orderItemId)))
            .andExpect(status().isConflict());
        assertThat(returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id())).isEmpty();
        assertStock(product.getId(), 0);

        BigDecimal expectedRefund = order.totalAmount().divide(new BigDecimal("2"), 2, java.math.RoundingMode.HALF_UP);
        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"One item arrived damaged.","items":[{"orderItemId":%d,"quantity":1}]}
                    """.formatted(orderItemId)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.refundAmount").value(expectedRefund.doubleValue()))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].quantity").value(1))
            .andExpect(jsonPath("$.items[0].sku").value(product.getSku()));

        String adminToken = createAdminToken();
        mockMvc.perform(patch("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE"}
                    """))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/orders/{id}/returns/receive", order.id())
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REFUNDED"))
            .andExpect(jsonPath("$.refundAmount").value(expectedRefund.doubleValue()));

        assertStock(product.getId(), 1);
        assertThat(returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id()).get(0).getRefundAmount())
            .isEqualByComparingTo(expectedRefund);
    }

    @Test
    void shouldAllowMultiplePartialReturnsWithoutExceedingPurchasedQuantityOrRefundTotal() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = createProduct();
        OrderResponseDTO order = createPaidDeliveredOrder(customer, product, 2);
        Long orderItemId = order.items().getFirst().id();
        String customerToken = bearer(customer.token());
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                    .header("Authorization", customerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"reason":"One item arrived damaged.","items":[{"orderItemId":%d,"quantity":1}]}
                        """.formatted(orderItemId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].quantity").value(1));
        }

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Another item arrived damaged.","items":[{"orderItemId":%d,"quantity":1}]}
                    """.formatted(orderItemId)))
            .andExpect(status().isConflict());
        mockMvc.perform(get("/api/orders/{id}", order.id())
                .header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.returnRequests.length()").value(2));

        String adminToken = bearer(createAdminToken());
        List<OrderReturn> returns = returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id());
        assertThat(returns).hasSize(2);
        for (OrderReturn orderReturn : returns) {
            mockMvc.perform(patch("/api/orders/{orderId}/returns/{returnId}", order.id(), orderReturn.getId())
                    .header("Authorization", adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"decision":"APPROVE"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
            mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/receive", order.id(), orderReturn.getId())
                    .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.id()).orElseThrow();
        List<PaymentRefund> refunds = paymentRefundRepository.findByPaymentIdOrderByCreatedAtAscIdAsc(payment.getId());
        assertThat(refunds).hasSize(2);
        assertThat(refunds.stream().map(PaymentRefund::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add))
            .isEqualByComparingTo(payment.getAmount());
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertStock(product.getId(), 2);
    }

    @Test
    void shouldValidateExchangeVariantsAndRequireOneReturnedProductLine() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product original = createProduct();
        Product sameFamilyVariant = createVariant(original, "M", "Blue", 2, new BigDecimal("25.00"));
        Product wrongPriceVariant = createVariant(original, "L", "Blue", 2, new BigDecimal("26.00"));
        Product unrelatedProduct = createProduct();
        OrderResponseDTO order = createPaidDeliveredOrderWithProducts(customer, List.of(original, unrelatedProduct));
        String customerToken = bearer(customer.token());

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Exchange two items.","items":[
                      {"orderItemId":%d,"quantity":1},
                      {"orderItemId":%d,"quantity":1}
                    ],"exchangeProductId":%d}
                    """.formatted(order.items().get(0).id(), order.items().get(1).id(), sameFamilyVariant.getId())))
            .andExpect(status().isConflict());
        assertThat(returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id())).isEmpty();

        OrderResponseDTO singleItemOrder = createPaidDeliveredOrder(customer, original);
        for (Product invalidReplacement : List.of(wrongPriceVariant, unrelatedProduct)) {
            mockMvc.perform(post("/api/orders/{id}/returns", singleItemOrder.id())
                    .header("Authorization", customerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"reason":"Exchange variant.","items":[{"orderItemId":%d,"quantity":1}],
                         "exchangeProductId":%d}
                        """.formatted(singleItemOrder.items().getFirst().id(), invalidReplacement.getId())))
                .andExpect(status().isConflict());
        }
        assertThat(returnRepository.findByOrderIdOrderByRequestedAtDesc(singleItemOrder.id())).isEmpty();
    }

    @Test
    void shouldAllowAdminToChooseAnAvailableVariantWhenTheRequestedVariantIsOutOfStock() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product original = createProduct();
        Product unavailable = createVariant(original, "M", "Blue", 1, new BigDecimal("25.00"));
        Product replacement = createVariant(original, "L", "Blue", 2, new BigDecimal("25.00"));
        OrderResponseDTO order = createPaidDeliveredOrder(customer, original);
        Long orderItemId = order.items().getFirst().id();
        String customerToken = bearer(customer.token());
        String adminToken = bearer(createAdminToken());

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"The size does not fit.","items":[{"orderItemId":%d,"quantity":1}],
                     "exchangeProductId":%d}
                    """.formatted(orderItemId, unavailable.getId())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.exchange.productId").value(unavailable.getId()))
            .andExpect(jsonPath("$.exchange.productFamilyId").value(original.getId()));

        OrderReturn orderReturn = returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id()).getFirst();
        mockMvc.perform(patch("/api/orders/{orderId}/returns/{returnId}", order.id(), orderReturn.getId())
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPROVED"));
        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/confirm-receipt",
                order.id(), orderReturn.getId())
                .header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RECEIVED"));

        unavailable.setStockQuantity(0);
        productRepository.saveAndFlush(unavailable);
        assertStock(original.getId(), 1);

        mockMvc.perform(patch("/api/orders/{orderId}/returns/{returnId}/exchange",
                order.id(), orderReturn.getId())
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"productId":%d}
                    """.formatted(replacement.getId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.exchange.productId").value(replacement.getId()));

        mockMvc.perform(put("/api/admin/inventory/{id}/reorder-point", replacement.getId())
                .header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":null,\"reorderPoint\":1}"))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/receive", order.id(), orderReturn.getId())
                .header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("EXCHANGE_PENDING"));
        assertStock(original.getId(), 2);
        assertStock(unavailable.getId(), 0);
        assertStock(replacement.getId(), 1);
        assertThat(notificationOutboxRepository.findAll()).anySatisfy(entry ->
            assertThat(entry.getEventKey()).startsWith("low-stock:" + replacement.getId() + ":1:"));
        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.id()).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(paymentRefundRepository.findByPaymentIdOrderByCreatedAtAscIdAsc(payment.getId())).isEmpty();
        assertThat(movements.findByProductId(replacement.getId(), PageRequest.of(0, 10)).getContent())
            .anySatisfy(movement -> assertThat(movement.getReason()).isEqualTo(InventoryMovementReason.RETURN_EXCHANGE));

        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/exchange/shipped",
                order.id(), orderReturn.getId())
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"carrier":"UPS","trackingNumber":"1ZEXCHANGE123"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("EXCHANGED"))
            .andExpect(jsonPath("$.exchange.carrier").value("UPS"))
            .andExpect(jsonPath("$.exchange.trackingNumber").value("1ZEXCHANGE123"))
            .andExpect(jsonPath("$.exchange.trackingUrl")
                .value("https://www.ups.com/track?tracknum=1ZEXCHANGE123"));
        assertThat(notificationOutboxRepository.findByEventKey(
            "return:" + orderReturn.getId() + ":EXCHANGED"
        )).isPresent();
        mockMvc.perform(get("/api/orders/{id}", order.id()).header("Authorization", customerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.returnRequest.status").value("EXCHANGED"))
            .andExpect(jsonPath("$.returnRequest.exchange.productId").value(replacement.getId()))
            .andExpect(jsonPath("$.returnRequest.exchange.trackingNumber").value("1ZEXCHANGE123"));
    }

    @Test
    void shouldAllowAdminToRefundAnExchangeWhenNoReplacementIsAvailableAtInspection() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product original = createProduct();
        Product replacement = createVariant(original, "M", "Blue", 1, new BigDecimal("25.00"));
        OrderResponseDTO order = createPaidDeliveredOrder(customer, original);
        String adminToken = bearer(createAdminToken());

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Exchange requested.","items":[{"orderItemId":%d,"quantity":1}],
                     "exchangeProductId":%d}
                    """.formatted(order.items().getFirst().id(), replacement.getId())))
            .andExpect(status().isCreated());
        OrderReturn orderReturn = returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id()).getFirst();
        mockMvc.perform(patch("/api/orders/{orderId}/returns/{returnId}", order.id(), orderReturn.getId())
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE"}
                    """))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/confirm-receipt",
                order.id(), orderReturn.getId())
                .header("Authorization", adminToken))
            .andExpect(status().isOk());

        replacement.setStockQuantity(0);
        productRepository.saveAndFlush(replacement);
        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/exchange/refund",
                order.id(), orderReturn.getId())
                .header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REFUNDED"))
            .andExpect(jsonPath("$.exchange").doesNotExist())
            .andExpect(jsonPath("$.adminNote").value(
                "Exchange converted to a refund because no eligible replacement was available."
            ));

        assertStock(original.getId(), 2);
        assertThat(paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.id()).orElseThrow().getStatus())
            .isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void shouldRequireCustomerTrackingAndAdminReceiptBeforeInspectionAndRefund() throws Exception {
        AuthResponseDTO customer = registerUser();
        AuthResponseDTO anotherCustomer = registerUser();
        Product product = createProduct();
        OrderResponseDTO order = createPaidDeliveredOrder(customer, product);
        String customerToken = bearer(customer.token());
        String adminToken = bearer(createAdminToken());

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"The item arrived damaged."}
                    """))
            .andExpect(status().isCreated());
        OrderReturn orderReturn = returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id()).get(0);
        mockMvc.perform(patch("/api/orders/{orderId}/returns/{returnId}", order.id(), orderReturn.getId())
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPROVED"));

        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/tracking", order.id(), orderReturn.getId())
                .header("Authorization", bearer(anotherCustomer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"carrier":"UPS","trackingNumber":"1ZRETURN123"}
                    """))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/tracking", order.id(), orderReturn.getId())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"carrier":"UPS","trackingNumber":"1ZRETURN123"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("IN_TRANSIT"))
            .andExpect(jsonPath("$.returnTrackingNumber").value("1ZRETURN123"));

        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/receive", order.id(), orderReturn.getId())
                .header("Authorization", adminToken))
            .andExpect(status().isConflict());
        assertStock(product.getId(), 1);
        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.id()).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);

        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/confirm-receipt",
                order.id(), orderReturn.getId())
                .header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RECEIVED"))
            .andExpect(jsonPath("$.receivedAt").isNotEmpty());
        assertStock(product.getId(), 1);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(notificationOutboxRepository.findByEventKey(
            "return:" + orderReturn.getId() + ":RECEIVED"
        )).isPresent();

        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/receive", order.id(), orderReturn.getId())
                .header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REFUNDED"));
        assertStock(product.getId(), 2);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void shouldListReturnsOldestFirstWithGlobalStatusCountsAndStatusFiltering() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = createProduct();
        OrderResponseDTO firstOrder = createPaidDeliveredOrder(customer, product);
        OrderResponseDTO secondOrder = createPaidDeliveredOrder(customer, product);
        String customerToken = bearer(customer.token());
        String adminToken = bearer(createAdminToken());

        for (OrderResponseDTO order : List.of(firstOrder, secondOrder)) {
            mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                    .header("Authorization", customerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"reason":"The item arrived damaged."}
                        """))
                .andExpect(status().isCreated());
        }
        OrderReturn firstReturn = returnRepository.findByOrderIdOrderByRequestedAtDesc(firstOrder.id()).get(0);

        mockMvc.perform(get("/api/admin/returns").header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.counts.REQUESTED").value(2))
            .andExpect(jsonPath("$.counts.APPROVED").value(0))
            .andExpect(jsonPath("$.overdueCount").value(0))
            .andExpect(jsonPath("$.items[0].slaOverdue").value(false))
            .andExpect(jsonPath("$.items[0].orderId").value(firstOrder.id()))
            .andExpect(jsonPath("$.items[0].orderNumber").value(firstOrder.orderNumber()))
            .andExpect(jsonPath("$.items[0].customerEmail").value(customer.email()))
            .andExpect(jsonPath("$.items[0].returnRequest.status").value("REQUESTED"))
            .andExpect(jsonPath("$.items[0].returnRequest.items[0].quantity").value(1));
        mockMvc.perform(get("/api/admin/returns")
                .header("Authorization", adminToken)
                .param("page", "1")
                .param("size", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page").value(1))
            .andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.items[0].orderId").value(secondOrder.id()));

        mockMvc.perform(patch("/api/orders/{orderId}/returns/{returnId}",
                firstOrder.id(), firstReturn.getId())
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE"}
                    """))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/returns")
                .header("Authorization", adminToken)
                .param("status", "APPROVED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.counts.REQUESTED").value(1))
            .andExpect(jsonPath("$.counts.APPROVED").value(1))
            .andExpect(jsonPath("$.items[0].returnRequest.status").value("APPROVED"));
        mockMvc.perform(get("/api/admin/returns")
                .header("Authorization", customerToken))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/returns")
                .header("Authorization", adminToken)
                .param("status", "UNKNOWN"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void shouldFlagReturnsThatExceedReviewTransitAndInspectionSlaThresholds() throws Exception {
        AuthResponseDTO customer = registerUser();
        String customerToken = bearer(customer.token());
        String adminToken = bearer(createAdminToken());
        OrderResponseDTO requestedOrder = createPaidDeliveredOrder(customer, createProduct());
        OrderResponseDTO transitOrder = createPaidDeliveredOrder(customer, createProduct());
        OrderResponseDTO receivedOrder = createPaidDeliveredOrder(customer, createProduct());
        List<OrderResponseDTO> orders = List.of(requestedOrder, transitOrder, receivedOrder);
        for (OrderResponseDTO order : orders) {
            mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                    .header("Authorization", customerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"reason":"The item arrived damaged."}
                        """))
                .andExpect(status().isCreated());
        }

        OrderReturn requestedReturn = returnRepository
            .findByOrderIdOrderByRequestedAtDesc(requestedOrder.id()).get(0);
        OrderReturn transitReturn = returnRepository
            .findByOrderIdOrderByRequestedAtDesc(transitOrder.id()).get(0);
        OrderReturn receivedReturn = returnRepository
            .findByOrderIdOrderByRequestedAtDesc(receivedOrder.id()).get(0);
        for (OrderReturn orderReturn : List.of(transitReturn, receivedReturn)) {
            mockMvc.perform(patch("/api/orders/{orderId}/returns/{returnId}",
                    orderReturn.getOrder().getId(), orderReturn.getId())
                    .header("Authorization", adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"decision":"APPROVE"}
                        """))
                .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/tracking",
                transitOrder.id(), transitReturn.getId())
                .header("Authorization", customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"carrier":"UPS","trackingNumber":"1ZRETURN123"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("IN_TRANSIT"));
        assertThat(transitReturn.getInTransitAt()).isNotNull();
        mockMvc.perform(post("/api/orders/{orderId}/returns/{returnId}/confirm-receipt",
                receivedOrder.id(), receivedReturn.getId())
                .header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RECEIVED"));

        Instant now = Instant.now();
        entityManager.createNativeQuery("UPDATE order_returns SET requested_at = :requestedAt WHERE id = :id")
            .setParameter("requestedAt", Timestamp.from(now.minus(2, ChronoUnit.DAYS)))
            .setParameter("id", requestedReturn.getId())
            .executeUpdate();
        transitReturn = returnRepository.findById(transitReturn.getId()).orElseThrow();
        transitReturn.setInTransitAt(now.minus(8, ChronoUnit.DAYS));
        returnRepository.save(transitReturn);
        receivedReturn = returnRepository.findById(receivedReturn.getId()).orElseThrow();
        receivedReturn.setReceivedAt(now.minus(3, ChronoUnit.DAYS));
        returnRepository.saveAndFlush(receivedReturn);
        entityManager.clear();

        mockMvc.perform(get("/api/admin/returns")
                .header("Authorization", adminToken)
                .param("status", "REQUESTED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.overdueCount").value(3))
            .andExpect(jsonPath("$.items[0].slaOverdue").value(true));
        mockMvc.perform(get("/api/admin/returns")
                .header("Authorization", adminToken)
                .param("status", "IN_TRANSIT"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].slaOverdue").value(true))
            .andExpect(jsonPath("$.items[0].slaDueAt").isNotEmpty());
        mockMvc.perform(get("/api/admin/returns")
                .header("Authorization", adminToken)
                .param("status", "RECEIVED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].slaOverdue").value(true));
    }

    @Test
    void shouldQueueOneInitialAndOneFollowUpAlertPerAdminForOverdueReturns() throws Exception {
        AuthResponseDTO customer = registerUser();
        OrderResponseDTO order = createPaidDeliveredOrder(customer, createProduct());
        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"The item arrived damaged."}
                    """))
            .andExpect(status().isCreated());

        OrderReturn orderReturn = returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id()).get(0);
        String adminToken = createAdminToken();
        User admin = userRepository.findByEmailIgnoreCase(jwtService.parseClaims(adminToken).getSubject())
            .orElseThrow();
        List<User> admins = userRepository.findAllByRole(Role.ADMIN);
        Instant now = Instant.now();
        entityManager.createNativeQuery("UPDATE order_returns SET requested_at = :requestedAt WHERE id = :id")
            .setParameter("requestedAt", Timestamp.from(now.minus(2, ChronoUnit.DAYS)))
            .setParameter("id", orderReturn.getId())
            .executeUpdate();
        entityManager.clear();

        String returnEventPrefix = "return-sla:" + orderReturn.getId() + ":";
        String eventPrefix = returnEventPrefix + "REQUESTED:" + admin.getId() + ":";
        assertThat(returnSlaEscalationService.scan(now)).isEqualTo(admins.size());
        var initialAlert = notificationOutboxRepository.findByEventKey(eventPrefix + "OVERDUE").orElseThrow();
        assertThat(initialAlert.getRecipientEmail()).isEqualTo(admin.getEmail());
        assertThat(initialAlert.getSubject()).contains("Return SLA overdue");
        assertThat(returnSlaEscalationService.scan(now)).isZero();
        assertThat(notificationOutboxRepository.findByEventKey(eventPrefix + "FOLLOWUP")).isEmpty();

        assertThat(returnSlaEscalationService.scan(now.plus(2, ChronoUnit.DAYS))).isEqualTo(admins.size());
        var followUpAlert = notificationOutboxRepository.findByEventKey(eventPrefix + "FOLLOWUP").orElseThrow();
        assertThat(followUpAlert.getRecipientEmail()).isEqualTo(admin.getEmail());
        assertThat(followUpAlert.getSubject()).contains("Return still overdue");
        assertThat(returnSlaEscalationService.scan(now.plus(2, ChronoUnit.DAYS))).isZero();
        assertThat(notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getEventKey().startsWith(returnEventPrefix)))
            .hasSize(2 * admins.size());
    }

    @Test
    void shouldReleaseReservedQuantitiesWhenReturnIsRejected() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = createProduct();
        OrderResponseDTO order = createPaidDeliveredOrder(customer, product);
        Long orderItemId = order.items().getFirst().id();
        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Wrong item.","items":[{"orderItemId":%d,"quantity":1}]}
                    """.formatted(orderItemId)))
            .andExpect(status().isCreated());

        OrderReturn orderReturn = returnRepository.findByOrderIdOrderByRequestedAtDesc(order.id()).get(0);
        mockMvc.perform(patch("/api/orders/{orderId}/returns/{returnId}", order.id(), orderReturn.getId())
                .header("Authorization", bearer(createAdminToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"REJECT"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REJECTED"));
        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Please reconsider.","items":[{"orderItemId":%d,"quantity":1}]}
                    """.formatted(orderItemId)))
            .andExpect(status().isCreated());
    }

    @Test
    void shouldUpdateDeliveredReturnWhenStripeRefundWebhookCompletes() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = createProduct();
        OrderResponseDTO orderResponse = createPaidDeliveredOrder(customer, product);
        Order order = orderRepository.findById(orderResponse.id()).orElseThrow();
        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.getId())
            .orElseThrow();
        payment.setPaymentMethod("STRIPE");
        payment.setStatus(PaymentStatus.REFUND_PENDING);
        payment.setPaymentIntentReference("pi_return_" + UUID.randomUUID().toString().replace("-", ""));
        payment.setRefundReference("re_return_" + UUID.randomUUID().toString().replace("-", ""));
        paymentRepository.saveAndFlush(payment);

        OrderReturn orderReturn = new OrderReturn();
        orderReturn.setOrder(order);
        orderReturn.setReason("Damaged item.");
        orderReturn.setStatus(ReturnStatus.REFUND_PENDING);
        BigDecimal partialRefund = payment.getAmount()
            .divide(new BigDecimal("2"), 2, java.math.RoundingMode.HALF_UP);
        orderReturn.setRefundAmount(partialRefund);
        returnRepository.saveAndFlush(orderReturn);
        PaymentRefund refund = new PaymentRefund();
        refund.setPayment(payment);
        refund.setOrderReturn(orderReturn);
        refund.setAmount(partialRefund);
        refund.setStatus(RefundStatus.PENDING);
        refund.setProviderReference(payment.getRefundReference());
        paymentRefundRepository.saveAndFlush(refund);

        String payload = """
            {
              "id": "evt_return_refund",
              "object": "event",
              "api_version": "%s",
              "created": 1700000001,
              "data": {
                "object": {
                  "id": "%s",
                  "object": "refund",
                  "amount": %d,
                  "currency": "usd",
                  "payment_intent": "%s",
                  "status": "succeeded"
                }
              },
              "livemode": false,
              "pending_webhooks": 1,
              "type": "refund.updated"
            }
            """.formatted(
                Stripe.API_VERSION,
                payment.getRefundReference(),
                partialRefund.movePointRight(2).longValueExact(),
                payment.getPaymentIntentReference()
            );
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
        mockMvc.perform(post("/api/payments/webhook")
                .header("Stripe-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders/{id}/activity", order.getId())
                .header("Authorization", bearer(createAdminToken())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events.length()").value(6))
            .andExpect(jsonPath("$.events[4].category").value("PAYMENT"))
            .andExpect(jsonPath("$.events[4].status").value("PARTIALLY_REFUNDED"))
            .andExpect(jsonPath("$.events[4].actor").doesNotExist())
            .andExpect(jsonPath("$.events[5].category").value("RETURN"))
            .andExpect(jsonPath("$.events[5].status").value("REFUNDED"))
            .andExpect(jsonPath("$.events[5].actor").doesNotExist());

        assertThat(returnRepository.findByOrderIdOrderByRequestedAtDesc(order.getId()).get(0).getStatus())
            .isEqualTo(ReturnStatus.REFUNDED);
        entityManager.flush();
        entityManager.clear();
        assertThat(paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.getId()).orElseThrow().getStatus())
            .isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
            .isEqualTo(com.example.commerce.entity.OrderStatus.DELIVERED);
    }

    @Test
    void shouldSendRestockAlertWhenAnInspectedReturnRestoresInventory() throws Exception {
        AuthResponseDTO customer = registerUser();
        Product product = createProduct();
        product.setStockQuantity(1);
        productRepository.saveAndFlush(product);
        OrderResponseDTO order = createPaidDeliveredOrder(customer, product);
        assertStock(product.getId(), 0);

        mockMvc.perform(put("/api/wishlist/{productId}/stock-alert", product.getId())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notifyWhenAvailable":true}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notifyWhenAvailable").value(true));
        var subscription = stockAlertSubscriptionRepository
            .findByUserIdAndProductId(
                userRepository.findByEmailIgnoreCase(customer.email()).orElseThrow().getId(),
                product.getId()
            )
            .orElseThrow();

        mockMvc.perform(post("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"The item arrived damaged."}
                    """))
            .andExpect(status().isCreated());

        String adminToken = createAdminToken();
        mockMvc.perform(patch("/api/orders/{id}/returns", order.id())
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVE"}
                    """))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/orders/{id}/returns/receive", order.id())
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REFUNDED"));

        assertStock(product.getId(), 1);
        assertThat(notificationOutboxRepository.findByEventKey(
            "stock-alert:" + subscription.getId() + ":" + subscription.getNotificationGeneration()
        )).isPresent();
    }

    private AuthResponseDTO registerUser() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "return-" + UUID.randomUUID() + "@example.com",
            "Password123!"
        );
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
    }

    private Product createProduct() {
        Product product = new Product();
        product.setSku("RETURN-" + UUID.randomUUID());
        product.setName("Returnable item");
        product.setPrice(new BigDecimal("25.00"));
        product.setStockQuantity(2);
        return productRepository.saveAndFlush(product);
    }

    private long createGuestOrder(Product product, String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/guest-orders")
                .header("Idempotency-Key", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email":"guest-return@example.com",
                     "shippingAddress":{"label":"Delivery","recipientName":"Taylor Customer","phone":"555-0100",
                       "addressLine1":"123 Main Street","city":"Springfield","region":"CA",
                       "postalCode":"90210","country":"US","defaultAddress":false},
                     "items":[{"productId":%d,"quantity":2}],"shippingOptionCode":"STANDARD"}
                    """.formatted(product.getId())))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("order").path("id").asLong();
    }

    private Product createVariant(
        Product parent,
        String size,
        String color,
        int stock,
        BigDecimal price
    ) {
        Product variant = new Product();
        variant.setParentProduct(parent);
        variant.setSku("RETURN-" + UUID.randomUUID());
        variant.setName(parent.getName());
        variant.setPrice(price);
        variant.setStockQuantity(stock);
        variant.setVariantSize(size);
        variant.setVariantColor(color);
        return productRepository.saveAndFlush(variant);
    }

    private OrderResponseDTO createPaidDeliveredOrder(AuthResponseDTO customer, Product product) throws Exception {
        return createPaidDeliveredOrder(customer, product, 1);
    }

    private OrderResponseDTO createPaidDeliveredOrder(
        AuthResponseDTO customer,
        Product product,
        int quantity
    ) throws Exception {
        return createPaidDeliveredOrderWithItems(
            customer,
            List.of(new OrderItemRequestDTO(product.getId(), quantity))
        );
    }

    private OrderResponseDTO createPaidDeliveredOrderWithProducts(AuthResponseDTO customer, List<Product> products)
        throws Exception {
        return createPaidDeliveredOrderWithItems(customer, products.stream()
            .map(product -> new OrderItemRequestDTO(product.getId(), 1))
            .toList());
    }

    private OrderResponseDTO createPaidDeliveredOrderWithItems(
        AuthResponseDTO customer,
        List<OrderItemRequestDTO> items
    ) throws Exception {
        long addressId = createAddress(customer);
        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            items,
            addressId
        );
        MvcResult result = mockMvc.perform(post("/api/orders")
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        OrderResponseDTO order = objectMapper.readValue(
            result.getResponse().getContentAsString(),
            OrderResponseDTO.class
        );

        mockMvc.perform(post("/api/orders/{id}/payments", order.id())
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"paymentMethod":"MOCK_SUCCESS"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        String adminToken = createAdminToken();
        mockMvc.perform(patch("/api/orders/{id}/status", order.id())
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"status":"SHIPPED","carrier":"Test Carrier","trackingNumber":"TRACK-1"}
                    """))
            .andExpect(status().isOk());
        mockMvc.perform(patch("/api/orders/{id}/status", order.id())
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"status":"DELIVERED"}
                    """))
            .andExpect(status().isOk());
        return order;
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

    private String createAdminToken() {
        User admin = new User();
        admin.setEmail("return-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("test-password-hash");
        admin.setRole(Role.ADMIN);
        return jwtService.generateToken(userRepository.saveAndFlush(admin));
    }

    private void assertStock(Long productId, int expectedQuantity) throws Exception {
        mockMvc.perform(get("/api/products/{id}", productId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stockQuantity").value(expectedQuantity));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
