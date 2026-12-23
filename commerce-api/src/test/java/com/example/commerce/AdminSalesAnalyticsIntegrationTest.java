package com.example.commerce;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.OrderReturnItem;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderReturnRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:admin_sales_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class AdminSalesAnalyticsIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired OrderReturnRepository returns;
    @Autowired ProductRepository products;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate jdbc;

    User customer;
    Product product;
    String admin;
    String customerToken;

    @BeforeEach
    void setUp() {
        admin = token(user(Role.ADMIN));
        customer = user(Role.CUSTOMER);
        customerToken = token(customer);
        product = new Product();
        product.setSku("SALES-SKU");
        product.setName("Current product name");
        product.setPrice(new BigDecimal("10.00"));
        product.setStockQuantity(10);
        products.saveAndFlush(product);
    }

    @Test
    void authorizesAndValidatesRequestsAndForwardsTheSpa() throws Exception {
        mockMvc.perform(get("/api/admin/sales").param("from", "2026-01-01").param("to", "2026-01-31"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/sales").header("Authorization", customerToken)
                .param("from", "2026-01-01").param("to", "2026-01-31"))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/sales")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        mockMvc.perform(get("/api/admin/sales").header("Authorization", admin))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/sales").header("Authorization", admin)
                .param("from", "2026-02-01").param("to", "2026-01-01"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/sales").header("Authorization", admin)
                .param("from", "not-a-date").param("to", "2026-01-01"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void reportsOrderCohortWithLatestPaymentAndCurrentRefundStates() throws Exception {
        Order paid = order("2026-01-01T00:00:00Z", OrderStatus.DELIVERED, "25.00", 2);
        payment(paid, PaymentStatus.FAILED, "2026-01-01T01:00:00Z");
        payment(paid, PaymentStatus.SUCCEEDED, "2026-01-01T01:00:00Z");
        payment(order("2026-01-31T23:59:59Z", OrderStatus.CANCELLED, "30.00", 3),
            PaymentStatus.REFUNDED, "2026-02-02T00:00:00Z");
        payment(order("2026-01-10T00:00:00Z", OrderStatus.DELIVERED, "40.00", 4),
            PaymentStatus.REFUND_PENDING, "2026-01-10T00:00:00Z");
        payment(order("2026-01-11T00:00:00Z", OrderStatus.CONFIRMED, "50.00", 5),
            PaymentStatus.REFUND_FAILED, "2026-01-11T00:00:00Z");
        Order partiallyRefunded = order("2026-01-14T00:00:00Z", OrderStatus.DELIVERED, "20.00", 2);
        payment(partiallyRefunded, PaymentStatus.PARTIALLY_REFUNDED, "2026-01-14T00:00:00Z");
        OrderReturn partialReturn = new OrderReturn();
        partialReturn.setOrder(partiallyRefunded);
        partialReturn.setReason("One item returned.");
        partialReturn.setStatus(ReturnStatus.REFUNDED);
        partialReturn.setRefundAmount(new BigDecimal("10.00"));
        OrderReturnItem returnedItem = new OrderReturnItem();
        returnedItem.setOrderItem(partiallyRefunded.getItems().getFirst());
        returnedItem.setQuantity(1);
        partialReturn.addItem(returnedItem);
        returns.saveAndFlush(partialReturn);
        order("2026-01-12T00:00:00Z", OrderStatus.PENDING, "60.00", 6);
        Order failed = order("2026-01-13T00:00:00Z", OrderStatus.CANCELLED, "70.00", 7);
        payment(failed, PaymentStatus.SUCCEEDED, "2026-01-12T00:00:00Z");
        payment(failed, PaymentStatus.FAILED, "2026-01-13T00:00:00Z");
        payment(order("2026-02-01T00:00:00Z", OrderStatus.DELIVERED, "90.00", 9),
            PaymentStatus.SUCCEEDED, "2026-02-01T00:00:00Z");
        payment(order("2025-12-31T23:59:59Z", OrderStatus.DELIVERED, "80.00", 8),
            PaymentStatus.SUCCEEDED, "2025-12-31T23:59:59Z");

        mockMvc.perform(get("/api/admin/sales").header("Authorization", admin)
                .param("from", "2026-01-01").param("to", "2026-01-31"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.currency").value("USD"))
            .andExpect(jsonPath("$.orderCount").value(7))
            .andExpect(jsonPath("$.paidOrders").value(5))
            .andExpect(jsonPath("$.grossPaid").value(165.00))
            .andExpect(jsonPath("$.refundedOrders").value(2))
            .andExpect(jsonPath("$.refundedAmount").value(40.00))
            .andExpect(jsonPath("$.netPaid").value(125.00))
            .andExpect(jsonPath("$.pendingRefundOrders").value(1))
            .andExpect(jsonPath("$.failedRefundOrders").value(1))
            .andExpect(jsonPath("$.orderStatuses.DELIVERED").value(3))
            .andExpect(jsonPath("$.orderStatuses.CANCELLED").value(2))
            .andExpect(jsonPath("$.orderStatuses.SHIPPED").value(0))
            .andExpect(jsonPath("$.topProducts.length()").value(1))
            .andExpect(jsonPath("$.topProducts[0].name").value("Snapshot chair"))
            .andExpect(jsonPath("$.topProducts[0].units").value(12))
            .andExpect(jsonPath("$.topProducts[0].merchandiseAmount").value(120.00));
        mockMvc.perform(get("/api/admin/sales").header("Authorization", admin)
                .param("from", "2024-01-01").param("to", "2024-01-01"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.orderCount").value(0))
            .andExpect(jsonPath("$.netPaid").value(0))
            .andExpect(jsonPath("$.topProducts.length()").value(0));
    }

    @Test
    void limitsAndOrdersTheTopSkus() throws Exception {
        for (int i = 1; i <= 11; i++) {
            Order order = order("2026-03-01T00:00:00Z", OrderStatus.DELIVERED, "10.00", i);
            jdbc.update("update order_items set sku_snapshot = ? where order_id = ?", "SKU-" + i, order.getId());
            payment(order, PaymentStatus.SUCCEEDED, "2026-03-01T00:00:00Z");
        }
        mockMvc.perform(get("/api/admin/sales").header("Authorization", admin)
                .param("from", "2026-03-01").param("to", "2026-03-01"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.topProducts.length()").value(10))
            .andExpect(jsonPath("$.topProducts[0].sku").value("SKU-11"))
            .andExpect(jsonPath("$.topProducts[9].sku").value("SKU-2"));
    }

    @Test
    void separatesCurrenciesAndSuppressesUnknownAmounts() throws Exception {
        Order usd = order("2026-04-01T00:00:00Z", OrderStatus.DELIVERED, "10.00", 1);
        payment(usd, PaymentStatus.SUCCEEDED, "2026-04-01T01:00:00Z");
        Order eur = order("2026-04-01T00:00:00Z", OrderStatus.DELIVERED, "20.00", 2);
        eur.setCurrency("EUR");
        payment(eur, PaymentStatus.SUCCEEDED, "2026-04-01T01:00:00Z");
        Order unknown = order("2026-04-01T00:00:00Z", OrderStatus.DELIVERED, "30.00", 3);
        unknown.setCurrency(null);
        payment(unknown, PaymentStatus.SUCCEEDED, "2026-04-01T01:00:00Z");
        orders.flush();

        mockMvc.perform(get("/api/admin/sales/currencies").header("Authorization", admin)
                .param("from", "2026-04-01").param("to", "2026-04-01"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.orderCount").value(3))
            .andExpect(jsonPath("$.groups[0].currency").doesNotExist())
            .andExpect(jsonPath("$.groups[0].grossPaid").doesNotExist())
            .andExpect(jsonPath("$.groups[0].topProducts[0].merchandiseAmount").doesNotExist())
            .andExpect(jsonPath("$.groups[1].currency").value("EUR"))
            .andExpect(jsonPath("$.groups[1].grossPaid").value(20))
            .andExpect(jsonPath("$.groups[2].currency").value("USD"))
            .andExpect(jsonPath("$.groups[2].grossPaid").value(10));
        mockMvc.perform(get("/api/admin/sales").header("Authorization", admin)
                .param("from", "2026-04-01").param("to", "2026-04-01"))
            .andExpect(status().isConflict());
    }

    private Order order(String created, OrderStatus status, String total, int units) {
        Order order = new Order();
        order.setUser(customer);
        order.setOrderNumber(UUID.randomUUID().toString());
        order.setIdempotencyKey(UUID.randomUUID().toString());
        order.setStatus(status);
        order.setCurrency("USD");
        order.setTotalAmount(new BigDecimal(total));
        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setSkuSnapshot("SALES-SKU");
        item.setProductNameSnapshot("Snapshot chair");
        item.setQuantity(units);
        item.setUnitPriceSnapshot(BigDecimal.TEN);
        item.setLineTotal(BigDecimal.TEN.multiply(BigDecimal.valueOf(units)));
        order.addItem(item);
        orders.saveAndFlush(order);
        jdbc.update("update orders set created_at = ? where id = ?", Timestamp.from(Instant.parse(created)), order.getId());
        return order;
    }

    private Payment payment(Order order, PaymentStatus status, String created) {
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setPaymentMethod("STRIPE");
        payment.setProviderReference(UUID.randomUUID().toString());
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        payment.setStatus(status);
        Payment savedPayment = payments.saveAndFlush(payment);
        jdbc.update("update payments set created_at = ? where id = ?", Timestamp.from(Instant.parse(created)),
            payment.getId());
        return savedPayment;
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("sales-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) {
        return "Bearer " + jwt.generateToken(user);
    }
}
