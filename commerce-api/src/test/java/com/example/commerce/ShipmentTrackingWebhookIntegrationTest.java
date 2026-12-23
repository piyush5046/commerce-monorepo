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
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.OrderActivityRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.CarrierTrackingLinkService;
import com.example.commerce.service.ProductService;
import com.example.commerce.security.JwtService;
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
    @Autowired private UserRepository users;
    @Autowired private JwtService jwtService;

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

        String inTransitEvent = detailedEventWithEstimate(orderNumber, "IN_TRANSIT", "transit-1",
            "2026-12-22T10:00:00Z", "Reno, NV", "2026-12-29T12:00:00Z");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(inTransitEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(inTransitEvent))
            .andExpect(status().isOk());

        String pickedUpEvent = detailedEvent(orderNumber, "PICKED_UP", "pickup-1",
            "2026-12-22T08:00:00Z", "Sacramento, CA");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(pickedUpEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(pickedUpEvent))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SHIPPED"))
            .andExpect(jsonPath("$.carrier").value("UPS"))
            .andExpect(jsonPath("$.trackingNumber").value("1Z999AA10123456784"))
            .andExpect(jsonPath("$.trackingUrl")
                .value("https://www.ups.com/track?tracknum=1Z999AA10123456784"))
            .andExpect(jsonPath("$.estimatedDeliveryAt").value("2026-12-29T12:00:00Z"));

        var shippedEmail = notifications.findByEventKey("order:" + orderId + ":SHIPPED").orElseThrow();
        assertThat(shippedEmail.getBodyText()).contains("Track your shipment: https://www.ups.com/track");
        assertThat(notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Estimated delivery updated - " + orderNumber))
            .toList()).hasSize(1);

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
        assertThat(notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Estimated delivery updated - " + orderNumber))
            .toList()).hasSize(1);

        String updatedDuplicateEvent = detailedEventWithEstimate(orderNumber, "IN_TRANSIT", "transit-1",
            "2026-12-22T10:00:00Z", "Reno, NV", "2026-12-29T18:00:00Z");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(updatedDuplicateEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(updatedDuplicateEvent))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.estimatedDeliveryAt").value("2026-12-29T18:00:00Z"));
        assertThat(notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Estimated delivery updated - " + orderNumber))
            .toList()).hasSize(2);

        String outForDeliveryEvent = detailedEventWithEstimate(orderNumber, "OUT_FOR_DELIVERY", "out-for-delivery-1",
            "2026-12-22T11:00:00Z", "Oakland, CA", "2026-12-30T16:30:00Z");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(outForDeliveryEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(outForDeliveryEvent))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.estimatedDeliveryAt").value("2026-12-30T16:30:00Z"));
        var outForDeliveryEmails = notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Out for delivery - " + orderNumber))
            .toList();
        assertThat(outForDeliveryEmails).hasSize(1);
        assertThat(outForDeliveryEmails.get(0).getBodyText())
            .contains("Oakland, CA", "Track your shipment: https://www.ups.com/track");
        var estimateEmails = notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Estimated delivery updated - " + orderNumber))
            .toList();
        assertThat(estimateEmails).hasSize(3);
        assertThat(estimateEmails).anySatisfy(entry ->
            assertThat(entry.getBodyText()).contains("2026-12-30T16:30:00Z",
                "Track your shipment: https://www.ups.com/track?tracknum=1Z999AA10123456784"));
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(outForDeliveryEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(outForDeliveryEvent))
            .andExpect(status().isOk());
        assertThat(notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Out for delivery - " + orderNumber)))
            .hasSize(1);
        assertThat(notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Estimated delivery updated - " + orderNumber)))
            .hasSize(3);

        String reusedIdEvent = detailedEvent(orderNumber, "DELIVERY_EXCEPTION", "out-for-delivery-1",
            "2026-12-22T11:00:00Z", "Oakland, CA");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(reusedIdEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reusedIdEvent))
            .andExpect(status().isConflict());
        String exceptionEvent = detailedEvent(orderNumber, "DELIVERY_EXCEPTION", "exception-1",
            "2026-12-22T12:00:00Z", "Oakland, CA");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(exceptionEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(exceptionEvent))
            .andExpect(status().isOk());
        var exceptionEmails = notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Delivery exception - " + orderNumber))
            .toList();
        assertThat(exceptionEmails).hasSize(1);
        assertThat(exceptionEmails.get(0).getBodyText()).contains("Oakland, CA");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(exceptionEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(exceptionEvent))
            .andExpect(status().isOk());
        assertThat(notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Delivery exception - " + orderNumber)))
            .hasSize(1);

        String mismatchedTrackingEvent = event(orderNumber, "UPS", "DIFFERENT-TRACKING", "DELIVERED");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(mismatchedTrackingEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(mismatchedTrackingEvent))
            .andExpect(status().isConflict());

        String deliveredEvent = detailedEvent(orderNumber, "DELIVERED", "delivered-1",
            "2026-12-22T14:00:00Z", "Oakland, CA");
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
                .header("X-Tracking-Signature", signature(inTransitEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(inTransitEvent))
            .andExpect(status().isOk());

        MvcResult deliveredOrder = mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELIVERED"))
            .andReturn();
        assertThat(objectMapper.readTree(deliveredOrder.getResponse().getContentAsString())
            .path("estimatedDeliveryAt").isNull()).isTrue();
        mockMvc.perform(get("/api/orders/{id}/shipment-events", orderId)
                .header("Authorization", "Bearer " + customer.token())
                .param("page", "0")
                .param("size", "3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events.length()").value(3))
            .andExpect(jsonPath("$.events[0].status").value("PICKED_UP"))
            .andExpect(jsonPath("$.events[0].location").value("Sacramento, CA"))
            .andExpect(jsonPath("$.events[1].status").value("IN_TRANSIT"))
            .andExpect(jsonPath("$.hasNext").value(true));
        mockMvc.perform(get("/api/orders/{id}/shipment-events", orderId)
                .header("Authorization", "Bearer " + customer.token())
                .param("page", "1")
                .param("size", "3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events.length()").value(2))
            .andExpect(jsonPath("$.events[0].status").value("DELIVERY_EXCEPTION"))
            .andExpect(jsonPath("$.events[1].status").value("DELIVERED"))
            .andExpect(jsonPath("$.hasNext").value(false));
        AuthResponseDTO otherCustomer = registerCustomer();
        mockMvc.perform(get("/api/orders/{id}/shipment-events", orderId)
                .header("Authorization", "Bearer " + otherCustomer.token()))
            .andExpect(status().isForbidden());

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

    @Test
    void customerPreferencesControlOptionalShipmentEmails() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        mockMvc.perform(get("/api/account/notification-preferences/shipment")
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outForDeliveryEmails").value(true))
            .andExpect(jsonPath("$.deliveryExceptionEmails").value(true))
            .andExpect(jsonPath("$.deliveryExceptionResolutionEmails").value(true))
            .andExpect(jsonPath("$.estimatedDeliveryEmails").value(true));
        mockMvc.perform(put("/api/account/notification-preferences/shipment")
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"outForDeliveryEmails":true,"deliveryExceptionEmails":true}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.deliveryExceptionResolutionEmails").value(true))
            .andExpect(jsonPath("$.estimatedDeliveryEmails").value(true));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/account/notification-preferences/shipment")
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"outForDeliveryEmails":false,"deliveryExceptionEmails":true,
                     "deliveryExceptionResolutionEmails":false,"estimatedDeliveryEmails":false}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outForDeliveryEmails").value(false))
            .andExpect(jsonPath("$.deliveryExceptionEmails").value(true))
            .andExpect(jsonPath("$.deliveryExceptionResolutionEmails").value(false))
            .andExpect(jsonPath("$.estimatedDeliveryEmails").value(false));

        ProductResponseDTO product = productService.createProduct(new ProductRequestDTO(
            "PREF-" + UUID.randomUUID(), "Preference item", new BigDecimal("25.00"), 5));
        MvcResult orderResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateOrderRequestDTO(
                    List.of(new OrderItemRequestDTO(product.id(), 1)), createAddress(customer)))))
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
            .andExpect(status().isOk());

        String outForDeliveryEvent = detailedEvent(orderNumber, "OUT_FOR_DELIVERY", "preference-out-1",
            "2026-12-22T11:00:00Z", "Oakland, CA");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(outForDeliveryEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(outForDeliveryEvent))
            .andExpect(status().isOk());
        assertThat(notifications.findByEventKey("order:" + orderId + ":SHIPPED")).isPresent();
        assertThat(notifications.findAll().stream()
            .noneMatch(entry -> entry.getSubject().equals("Out for delivery - " + orderNumber))).isTrue();

        String estimateEvent = detailedEventWithEstimate(orderNumber, "IN_TRANSIT", "preference-estimate-1",
            "2026-12-22T11:30:00Z", "Oakland, CA", "2026-12-29T12:00:00Z");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(estimateEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(estimateEvent))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.estimatedDeliveryAt").value("2026-12-29T12:00:00Z"));
        assertThat(notifications.findAll().stream()
            .noneMatch(entry -> entry.getSubject().equals("Estimated delivery updated - " + orderNumber))).isTrue();

        String exceptionEvent = detailedEvent(orderNumber, "DELIVERY_EXCEPTION", "preference-exception-1",
            "2026-12-22T12:00:00Z", "Oakland, CA");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(exceptionEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(exceptionEvent))
            .andExpect(status().isOk());
        assertThat(notifications.findAll().stream()
            .anyMatch(entry -> entry.getSubject().equals("Delivery exception - " + orderNumber))).isTrue();
        JsonNode shipmentEvents = objectMapper.readTree(mockMvc.perform(get("/api/orders/{id}/shipment-events", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("events");
        long eventId = 0;
        for (JsonNode shipmentEvent : shipmentEvents) {
            if (shipmentEvent.path("status").asText().equals("DELIVERY_EXCEPTION")) {
                eventId = shipmentEvent.path("id").asLong();
                break;
            }
        }
        assertThat(eventId).isPositive();
        mockMvc.perform(put("/api/admin/shipment-exceptions/{id}/resolve", eventId)
                .header("Authorization", "Bearer " + createAdminToken("preference-admin@example.com"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resolutionNote\":\"Carrier confirmed a new delivery attempt.\"}"))
            .andExpect(status().isOk());
        assertThat(notifications.findAll().stream()
            .noneMatch(entry -> entry.getSubject().equals("Delivery exception resolved - " + orderNumber))).isTrue();
    }

    @Test
    void adminsCanResolveDeliveryExceptionsAndResolutionAppearsInOrderActivity() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        ProductResponseDTO product = productService.createProduct(new ProductRequestDTO(
            "EXCEPTION-" + UUID.randomUUID(), "Exception item", new BigDecimal("25.00"), 5));
        MvcResult orderResult = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customer.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateOrderRequestDTO(
                    List.of(new OrderItemRequestDTO(product.id(), 1)), createAddress(customer)))))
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
            .andExpect(status().isOk());

        String exceptionEvent = detailedEvent(orderNumber, "DELIVERY_EXCEPTION", "admin-exception-1",
            "2026-12-22T12:00:00Z", "Oakland, CA");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(exceptionEvent))
                .contentType(MediaType.APPLICATION_JSON)
                .content(exceptionEvent))
            .andExpect(status().isOk());
        long eventId = objectMapper.readTree(mockMvc.perform(get("/api/orders/{id}/shipment-events", orderId)
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("events").get(0).path("id").asLong();

        String adminEmail = "shipment-admin-" + UUID.randomUUID() + "@example.com";
        String adminToken = createAdminToken(adminEmail);
        mockMvc.perform(get("/api/admin/shipment-exceptions"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/shipment-exceptions")
                .header("Authorization", "Bearer " + customer.token()))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/shipment-exceptions")
                .header("Authorization", "Bearer " + adminToken)
                .param("status", "OPEN")
                .param("size", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].id").value(eventId))
            .andExpect(jsonPath("$.items[0].orderNumber").value(orderNumber))
            .andExpect(jsonPath("$.items[0].location").value("Oakland, CA"))
            .andExpect(jsonPath("$.items[0].trackingUrl")
                .value("https://www.ups.com/track?tracknum=1Z999AA10123456784"));
        mockMvc.perform(get("/api/admin/shipment-exceptions")
                .header("Authorization", "Bearer " + adminToken)
                .param("status", "INVALID"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/shipment-exceptions/{id}/resolve", eventId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resolutionNote\":\"  \"}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/shipment-exceptions/{id}/resolve", eventId)
                .header("Authorization", "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resolutionNote\":\"Carrier confirmed a new delivery attempt.\"}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/shipment-exceptions/{id}/resolve", eventId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resolutionNote\":\"Carrier confirmed a new delivery attempt.\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.resolutionNote").value("Carrier confirmed a new delivery attempt."))
            .andExpect(jsonPath("$.resolvedBy").value(adminEmail))
            .andExpect(jsonPath("$.resolvedAt").isNotEmpty());
        var resolutionEmails = notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Delivery exception resolved - " + orderNumber))
            .toList();
        assertThat(resolutionEmails).hasSize(1);
        assertThat(resolutionEmails.get(0).getRecipientEmail()).isEqualTo(customer.email());
        assertThat(resolutionEmails.get(0).getBodyText())
            .contains("does not confirm delivery", "Track your shipment: https://www.ups.com/track")
            .doesNotContain("Carrier confirmed a new delivery attempt.");
        mockMvc.perform(put("/api/admin/shipment-exceptions/{id}/resolve", eventId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resolutionNote\":\"Duplicate resolution.\"}"))
            .andExpect(status().isConflict());
        assertThat(notifications.findAll().stream()
            .filter(entry -> entry.getSubject().equals("Delivery exception resolved - " + orderNumber)))
            .hasSize(1);
        mockMvc.perform(get("/api/admin/shipment-exceptions")
                .header("Authorization", "Bearer " + adminToken)
                .param("status", "OPEN"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/admin/shipment-exceptions")
                .header("Authorization", "Bearer " + adminToken)
                .param("status", "RESOLVED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].resolutionNote").value("Carrier confirmed a new delivery attempt."));

        var timeline = activities.findByOrderIdOrderByIdAsc(orderId,
            org.springframework.data.domain.PageRequest.of(0, 30));
        assertThat(timeline.getContent().stream()
            .filter(activity -> activity.getStatus().equals("DELIVERY_EXCEPTION_RESOLVED"))
            .map(activity -> activity.getActor()))
            .containsExactly(adminEmail);
    }

    @Test
    void guestCanReadTrackingEventsUsingTheGuestOrderToken() throws Exception {
        ProductResponseDTO product = productService.createProduct(new ProductRequestDTO(
            "GUEST-TRACK-" + UUID.randomUUID(), "Guest tracked item", new BigDecimal("25.00"), 5));
        String token = UUID.randomUUID().toString();
        String checkout = """
            {
              "email":"guest-tracking@example.com",
              "shippingAddress":{
                "label":"Delivery","recipientName":"Taylor Customer","phone":"555-0100",
                "addressLine1":"123 Main Street","city":"Springfield","region":"CA",
                "postalCode":"90210","country":"US","defaultAddress":false
              },
              "items":[{"productId":%d,"quantity":1}],
              "shippingOptionCode":"STANDARD"
            }
            """.formatted(product.id());
        MvcResult checkoutResult = mockMvc.perform(post("/api/guest-orders")
                .header("Idempotency-Key", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(checkout))
            .andExpect(status().isCreated())
            .andReturn();
        JsonNode guestOrder = objectMapper.readTree(checkoutResult.getResponse().getContentAsString()).path("order");
        long orderId = guestOrder.path("id").asLong();

        mockMvc.perform(post("/api/orders/{id}/payments", orderId)
                .header("X-Guest-Order-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"STRIPE\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        String event = detailedEventWithEstimate(guestOrder.path("orderNumber").asText(), "OUT_FOR_DELIVERY",
            "guest-event-1", "2026-12-22T11:00:00Z", "Springfield, CA", "2026-12-29T12:00:00Z");
        mockMvc.perform(post("/api/shipment-tracking/webhook")
                .header("X-Tracking-Signature", signature(event))
                .contentType(MediaType.APPLICATION_JSON)
                .content(event))
            .andExpect(status().isOk());
        assertThat(notifications.findAll().stream().anyMatch(entry ->
                entry.getSubject().equals("Out for delivery - " + guestOrder.path("orderNumber").asText())
                    && entry.getRecipientEmail().equals("guest-tracking@example.com"))).isTrue();

        mockMvc.perform(get("/api/guest-orders/shipment-events").param("token", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.events.length()").value(1))
            .andExpect(jsonPath("$.events[0].status").value("OUT_FOR_DELIVERY"))
            .andExpect(jsonPath("$.events[0].location").value("Springfield, CA"));
        mockMvc.perform(get("/api/guest-orders").param("token", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.order.estimatedDeliveryAt").value("2026-12-29T12:00:00Z"));
        mockMvc.perform(get("/api/guest-orders/shipment-events").param("token", UUID.randomUUID().toString()))
            .andExpect(status().isNotFound());
    }

    private String event(String orderNumber, String carrier, String trackingNumber, String status) {
        return """
            {"orderNumber":"%s","carrier":"%s","trackingNumber":"%s","status":"%s"}
            """.formatted(orderNumber, carrier, trackingNumber, status);
    }

    private String detailedEvent(String orderNumber, String status, String eventId, String occurredAt, String location) {
        return """
            {"orderNumber":"%s","carrier":"UPS","trackingNumber":"1Z999AA10123456784",
             "status":"%s","eventId":"%s","occurredAt":"%s","location":"%s"}
            """.formatted(orderNumber, status, eventId, occurredAt, location);
    }

    private String detailedEventWithEstimate(
        String orderNumber,
        String status,
        String eventId,
        String occurredAt,
        String location,
        String estimatedDeliveryAt
    ) {
        return """
            {"orderNumber":"%s","carrier":"UPS","trackingNumber":"1Z999AA10123456784",
             "status":"%s","eventId":"%s","occurredAt":"%s","location":"%s",
             "estimatedDeliveryAt":"%s"}
            """.formatted(orderNumber, status, eventId, occurredAt, location, estimatedDeliveryAt);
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

    private String createAdminToken(String email) {
        User admin = new User();
        admin.setEmail(email);
        admin.setPasswordHash("unused");
        admin.setRole(Role.ADMIN);
        return jwtService.generateToken(users.saveAndFlush(admin));
    }
}
