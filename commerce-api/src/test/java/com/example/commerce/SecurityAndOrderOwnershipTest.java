package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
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
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:security_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class SecurityAndOrderOwnershipTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private NotificationOutboxRepository notificationOutboxRepository;

    @Test
    void shouldReturn401WhenAccessingOrdersWithoutToken() throws Exception {
        mockMvc.perform(get("/api/orders"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldReturn403WhenCustomerCreatesProduct() throws Exception {
        AuthResponseDTO customer = registerUser("customer-" + UUID.randomUUID() + "@example.com");

        String productJson = """
            {
              "sku": "FORBIDDEN-SKU-1",
              "name": "Unauthorized Item",
              "price": 29.99,
              "stockQuantity": 5
            }
            """;

        mockMvc.perform(post("/api/products")
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(productJson))
            .andExpect(status().isForbidden());
    }

    @Test
    void shouldIsolateOrdersBetweenUserAAndUserB() throws Exception {
        Product product = new Product();
        product.setSku("OWN-SKU-" + System.nanoTime());
        product.setName("Desk Mat");
        product.setPrice(new BigDecimal("25.00"));
        product.setStockQuantity(10);
        product = productRepository.saveAndFlush(product);

        AuthResponseDTO userA = registerUser("user-a-" + UUID.randomUUID() + "@example.com");
        AuthResponseDTO userB = registerUser("user-b-" + UUID.randomUUID() + "@example.com");

        CreateOrderRequestDTO orderRequest = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.getId(), 2)),
            createAddress(userA)
        );

        String orderKey = UUID.randomUUID().toString();
        // User A creates an order
        MvcResult createResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + userA.token())
                .header("Idempotency-Key", orderKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(orderRequest)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.totalAmount").value(50.00))
            .andReturn();

        OrderResponseDTO userAOrder = objectMapper.readValue(
            createResult.getResponse().getContentAsString(),
            OrderResponseDTO.class
        );
        mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + userA.token())
                .header("Idempotency-Key", orderKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(orderRequest)))
            .andExpect(status().isCreated());

        Order legacy = new Order();
        legacy.setOrderNumber("OLD-" + UUID.randomUUID());
        legacy.setIdempotencyKey(UUID.randomUUID().toString());
        legacy.setStatus(OrderStatus.CONFIRMED);
        legacy.setTotalAmount(BigDecimal.TEN);
        legacy.setUser(userRepository.findByEmailIgnoreCase(userA.email()).orElseThrow());
        legacy = orderRepository.saveAndFlush(legacy);
        mockMvc.perform(get("/api/orders/{id}/activity", legacy.getId())
                .header("Authorization", "Bearer " + userA.token()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.events.length()").value(0));

        Product updated = productRepository.findById(product.getId()).orElseThrow();
        updated.setName("Renamed item");
        updated.setPrice(new BigDecimal("99.00"));
        productRepository.saveAndFlush(updated);
        mockMvc.perform(get("/orders/{id}/receipt", userAOrder.id()))
            .andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        mockMvc.perform(get("/api/orders/{id}", userAOrder.id()))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/orders/{id}", userAOrder.id())
                .header("Authorization", "Bearer " + userA.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].productNameSnapshot").value("Desk Mat"))
            .andExpect(jsonPath("$.items[0].unitPriceSnapshot").value(25.00))
            .andExpect(jsonPath("$.totalAmount").value(50.00))
            .andExpect(jsonPath("$.shippingAddress.addressLine1").value("123 Main Street"));

        User admin = new User();
        admin.setEmail("receipt-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("unused");
        admin.setRole(Role.ADMIN);
        userRepository.saveAndFlush(admin);
        mockMvc.perform(get("/api/orders/{id}", userAOrder.id())
                .header("Authorization", "Bearer " + jwtService.generateToken(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].productNameSnapshot").value("Desk Mat"));

        mockMvc.perform(get("/api/orders/{id}/activity", userAOrder.id()))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/orders/{id}/activity", userAOrder.id())
                .header("Authorization", "Bearer " + userB.token()))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/orders/{id}/activity", userAOrder.id())
                .header("Authorization", "Bearer " + userA.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events.length()").value(1))
            .andExpect(jsonPath("$.events[0].category").value("ORDER"))
            .andExpect(jsonPath("$.events[0].status").value("CREATED"))
            .andExpect(jsonPath("$.events[0].actor").doesNotExist());
        mockMvc.perform(get("/api/orders/{id}/activity", userAOrder.id())
                .header("Authorization", "Bearer " + jwtService.generateToken(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events[0].actor").value(userA.email()));
        mockMvc.perform(get("/api/orders/{id}/activity", userAOrder.id())
                .header("Authorization", "Bearer " + userA.token()).param("size", "101"))
            .andExpect(status().isBadRequest());

        // User B calling GET /api/orders/{id} for User A's order receives 403 Forbidden
        mockMvc.perform(get("/api/orders/{id}", userAOrder.id())
                .header("Authorization", "Bearer " + userB.token()))
            .andExpect(status().isForbidden());

        // User B calling GET /api/orders does not include User A's order
        MvcResult listResult = mockMvc.perform(get("/api/orders")
                .header("Authorization", "Bearer " + userB.token()))
            .andExpect(status().isOk())
            .andReturn();

        OrderResponseDTO[] userBOrders = objectMapper.readValue(
            listResult.getResponse().getContentAsString(),
            OrderResponseDTO[].class
        );

        assertThat(userBOrders)
            .extracting(OrderResponseDTO::id)
            .doesNotContain(userAOrder.id());
    }

    @Test
    void shouldAllowAdminToCreateProduct() throws Exception {
        User admin = new User();
        admin.setEmail("admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("$2a$10$notusedinjwttestonlyhashplaceholder123456789012345678");
        admin.setRole(Role.ADMIN);
        admin = userRepository.saveAndFlush(admin);

        String adminToken = jwtService.generateToken(admin);

        String productJson = """
            {
              "sku": "ADMIN-SKU-%s",
              "name": "Admin Item",
              "price": 49.99,
              "stockQuantity": 15
            }
            """.formatted(System.nanoTime());

        mockMvc.perform(post("/api/products")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(productJson))
            .andExpect(status().isCreated());
    }

    @Test
    void shouldAllowAdminLifecycleAndRejectInvalidTransition() throws Exception {
        Product product = new Product();
        product.setSku("ADMIN-LIFE-SKU-" + System.nanoTime());
        product.setName("Lifecycle Item");
        product.setPrice(new BigDecimal("20.00"));
        product.setStockQuantity(5);
        product = productRepository.saveAndFlush(product);

        AuthResponseDTO customer = registerUser("lifecycle-" + UUID.randomUUID() + "@example.com");
        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.getId(), 2)),
            createAddress(customer)
        );

        MvcResult createResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();

        OrderResponseDTO order = objectMapper.readValue(
            createResult.getResponse().getContentAsString(),
            OrderResponseDTO.class
        );

        User admin = new User();
        admin.setEmail("admin-life-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("$2a$10$notusedinjwttestonlyhashplaceholder123456789012345678");
        admin.setRole(Role.ADMIN);
        admin = userRepository.saveAndFlush(admin);
        String adminToken = jwtService.generateToken(admin);

        mockMvc.perform(patch("/api/orders/{id}/status", order.id())
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"status":"SHIPPED","carrier":"UPS","trackingNumber":"1Z123"}
                    """))
            .andExpect(status().isConflict());

        Order persistedOrder = orderRepository.findById(order.id()).orElseThrow();
        Payment payment = new Payment();
        payment.setOrder(persistedOrder);
        payment.setAmount(persistedOrder.getTotalAmount());
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setPaymentMethod("STRIPE");
        payment.setProviderReference("test-paid-" + UUID.randomUUID());
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        paymentRepository.saveAndFlush(payment);

        mockMvc.perform(patch("/api/orders/{id}/status", order.id())
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SHIPPED\",\"carrier\":\"UPS\"}"))
            .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/orders/{id}/status", order.id())
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SHIPPED\",\"carrier\":\" UPS \",\"trackingNumber\":\" 1Z123 \"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SHIPPED"))
            .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
            .andExpect(jsonPath("$.carrier").value("UPS"))
            .andExpect(jsonPath("$.trackingNumber").value("1Z123"))
            .andExpect(jsonPath("$.shippedAt").isNotEmpty());
        assertThat(notificationOutboxRepository.findByEventKey("order:" + order.id() + ":SHIPPED"))
            .isPresent();

        mockMvc.perform(post("/api/orders/{id}/cancel", order.id())
            .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/orders/{id}/status", order.id())
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CONFIRMED\"}"))
            .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/orders/{id}/status", order.id())
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DELIVERED\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELIVERED"))
            .andExpect(jsonPath("$.deliveredAt").isNotEmpty())
            .andExpect(jsonPath("$.trackingNumber").value("1Z123"));
        assertThat(notificationOutboxRepository.findByEventKey("order:" + order.id() + ":DELIVERED"))
            .isPresent();

        mockMvc.perform(get("/api/orders")
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].paymentStatus").value("SUCCEEDED"))
            .andExpect(jsonPath("$[0].carrier").value("UPS"))
            .andExpect(jsonPath("$[0].trackingNumber").value("1Z123"))
            .andExpect(jsonPath("$[0].deliveredAt").isNotEmpty());
    }

    @Test
    void shouldRejectCustomerStatusUpdateAndRestoreStockWhenCancelled() throws Exception {
        Product product = new Product();
        product.setSku("CANCEL-SKU-" + System.nanoTime());
        product.setName("Cancel Item");
        product.setPrice(new BigDecimal("12.00"));
        product.setStockQuantity(7);
        product = productRepository.saveAndFlush(product);

        AuthResponseDTO customer = registerUser("cancel-" + UUID.randomUUID() + "@example.com");
        CreateOrderRequestDTO request = new CreateOrderRequestDTO(
            List.of(new OrderItemRequestDTO(product.getId(), 3)),
            createAddress(customer)
        );

        MvcResult createResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();

        OrderResponseDTO order = objectMapper.readValue(
            createResult.getResponse().getContentAsString(),
            OrderResponseDTO.class
        );

        mockMvc.perform(patch("/api/orders/{id}/status", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"status":"SHIPPED","carrier":"UPS","trackingNumber":"1Z123"}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/orders/{id}/cancel", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(notificationOutboxRepository.findByEventKey("order:" + order.id() + ":CANCELLED"))
            .isPresent();

        Product reloaded = productRepository.findById(product.getId()).orElseThrow();
        assertThat(reloaded.getStockQuantity()).isEqualTo(7);

        mockMvc.perform(post("/api/orders/{id}/cancel", order.id())
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    private AuthResponseDTO registerUser(String email) throws Exception {
        RegisterRequestDTO req = new RegisterRequestDTO(email, "Password123!");
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();

        return objectMapper.readValue(
            result.getResponse().getContentAsString(),
            AuthResponseDTO.class
        );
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