package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.OrderActivityRepository;
import com.example.commerce.service.CarrierTrackingLinkService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:shipment_tracking_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.payment.provider=mock",
    "app.shipment-tracking.webhook-secret=test-shipment-secret"
})
@AutoConfigureMockMvc
@Transactional
class ShipmentTrackingWebhookIntegrationTest {
    private static final String WEBHOOK_SECRET = "test-shipment-secret";

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper objectMapper;
    @Autowired private ProductService productService;
    @Autowired private CarrierTrackingLinkService trackingLinks;
    @Autowired private NotificationOutboxRepository notifications;
    @Autowired private OrderActivityRepository activities;

    @Test
    void verifiesWebhookAndAdvancesPaidOrderMonotonicallyAndIdempotently() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        long addressId = createAddress(customer);
        ProductResponseDTO product = productService.createProduct(new ProductRequestDTO(
            "TRACK-" + UUID.randomUUID(), "Tracked item", new BigDecimal("25.00"), 5));
        MvcResult orderResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateOrderRequestDTO(
                    List.of(new OrderItemRequestDTO(product.id(), 1)), addressId))))
            .andExpect(status().isCreated())
            .andReturn();
        JsonNode order = objectMapper.readTree(orderResult.getResponse().getContentAsString());
        long orderId = order.path("id").asLong();
        String orderNumber = order.path("orderNumber").asText();

        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"STRIPE\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        String inTransitEvent = event(orderNumber, "UPS", "1Z999AA10123456784", "IN_TRANSIT");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(inTransitEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(inTransitEvent))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SHIPPED"))
            .andExpect(jsonPath("$.carrier").value("UPS"))
            .andExpect(jsonPath("$.trackingNumber").value("1Z999AA10123456784"))
            .andExpect(jsonPath("$.trackingUrl")
                .value("https://www.ups.com/track?tracknum=1Z999AA10123456784"));

        var shippedEmail = notifications.findByEventKey("order:" + orderId + ":SHIPPED").orElseThrow();
        assertThat(shippedEmail.getBodyText()).contains("Track your shipment: https://www.ups.com/track");

        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", "0".repeat(64))
                .contentType(MediaType.APPLICATION_JSON)
                .content(event(orderNumber, "UPS", "1Z999AA10123456784", "DELIVERED")))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(inTransitEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(inTransitEvent))
            .andExpect(status().isOk());

        String mismatchedTrackingEvent = event(orderNumber, "UPS", "DIFFERENT-TRACKING", "DELIVERED");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(mismatchedTrackingEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(mismatchedTrackingEvent))
            .andExpect(status().isConflict());

        String deliveredEvent = event(orderNumber, "UPS", "1Z999AA10123456784", "DELIVERED");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(deliveredEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(deliveredEvent))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(deliveredEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(deliveredEvent))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(
                    event(orderNumber, "UPS", "1Z999AA10123456784", "IN_TRANSIT")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(inTransitEvent))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELIVERED"));
        assertThat(notifications.findByEventKey("order:" + orderId + ":DELIVERED")).isPresent();
        var timeline = activities.findByOrderIdOrderByIdAsc(orderId, org.springframework.data.domain.PageRequest.of(0, 20));
        assertThat(timeline.getContent().stream().filter(item -> item.getStatus().equals("SHIPPED"))).hasSize(1);
        assertThat(timeline.getContent().stream().filter(item -> item.getStatus().equals("DELIVERED"))).hasSize(1);
        assertThat(timeline.getContent().stream().filter(item -> item.getActor().equals("System"))).hasSize(2);
    }

    @Test
    void rejectsUnpaidShipmentEventsAndDoesNotGenerateLinksForUnknownCarriers() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        long addressId = createAddress(customer);
        ProductResponseDTO product = productService.createProduct(new ProductRequestDTO(
            "UNPAID-" + UUID.randomUUID(), "Unpaid item", new BigDecimal("25.00"), 5));
        MvcResult orderResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateOrderRequestDTO(
                    List.of(new OrderItemRequestDTO(product.id(), 1)), addressId))))
            .andExpect(status().isCreated())
            .andReturn();
        JsonNode order = objectMapper.readTree(orderResult.getResponse().getContentAsString());
        String orderNumber = order.path("orderNumber").asText();

        String event = event(orderNumber, "UPS", "1Z999AA10123456784", "IN_TRANSIT");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(event))
                .contentType(MediaType.APPLICATION_JSON)
                .content(event))
            .andExpect(status().isConflict());
        mockMvc.perform(get("/api/orders/{id}", order.path("id").asLong())
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertThat(trackingLinks.url("DHL", "1234567890"))
            .isEqualTo("https://www.dhl.com/global-en/home/tracking.html?tracking-id=1234567890");
        assertThat(trackingLinks.url("Unlisted Carrier", "1234567890")).isNull();
    }

    private String event(String orderNumber, String carrier, String trackingNumber, String status) {
        return """
            {"orderNumber":"%s","carrier":"%s","trackingNumber":"%s","status":"%s"}
            """.formatted(orderNumber, carrier, trackingNumber, status);
    }

    private String signature(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private AuthResponseDTO registerCustomer() throws Exception {
        String email = "tracking-" + UUID.randomUUID() + "@example.com";
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RegisterRequestDTO(email, "Password123!"))))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
    }

    private long createAddress(AuthResponseDTO customer) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/addresses")
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"label":"Home","recipientName":"Taylor Customer","phone":"555-0100",
                     "addressLine1":"123 Main Street","city":"Springfield","region":"CA",
                     "postalCode":"90210","country":"US","defaultAddress":true}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asLong();
    }
}
