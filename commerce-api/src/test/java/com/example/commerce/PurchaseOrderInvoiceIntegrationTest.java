package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:purchase_invoice_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class PurchaseOrderInvoiceIntegrationTest {
    private static final String BASE = "/api/admin/purchase-orders";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired PaymentRepository payments;
    @Autowired InventoryMovementRepository movements;
    @Autowired JwtService jwt;
    String admin;
    String customer;

    @BeforeEach
    void setUp() {
        admin = token(Role.ADMIN);
        customer = token(Role.CUSTOMER);
    }

    @Test
    void tracksPartialInvoicesAndLiveQuantityAndPriceDiscrepanciesWithoutAffectingStock() throws Exception {
        long productId = product();
        JsonNode order = order(productId, "\"costCurrency\":\"USD\",", "\"unitCost\":\"10.00\",");
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        String invoice = invoice("INV-1", "usd", line, "2", "12.50", UUID.randomUUID().toString());
        long paymentsBefore = payments.count();
        long movementsBefore = movements.findByProductId(productId, PageRequest.of(0, 10)).getTotalElements();

        JsonNode first = json(postJson(id, invoice).andExpect(status().isCreated())
            .andExpect(jsonPath("$.currency").value("USD"))
            .andExpect(jsonPath("$.subtotal").value("25.00"))
            .andExpect(jsonPath("$.lines[0].comparison").value("ABOVE")));
        long invoiceId = first.get("id").asLong();
        mvc.perform(get(BASE + "/{id}/invoice-reconciliation", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$[0].orderedQuantity").value(3))
            .andExpect(jsonPath("$[0].receivedQuantity").value(0))
            .andExpect(jsonPath("$[0].invoicedQuantity").value("2"))
            .andExpect(jsonPath("$[0].exceedsReceived").value(true))
            .andExpect(jsonPath("$[0].exceedsOrdered").value(false));
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(4);
        assertThat(payments.count()).isEqualTo(paymentsBefore);
        assertThat(movements.findByProductId(productId, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(movementsBefore);

        mvc.perform(post(BASE + "/{id}/receipts", id).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestKey\":\"" + UUID.randomUUID()
                    + "\",\"lineId\":" + line + ",\"quantity\":2,\"expectedReceived\":0}"))
            .andExpect(status().isOk());
        mvc.perform(get(BASE + "/{id}/invoice-reconciliation", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].exceedsReceived").value(false));
        postJson(id, invoice("INV-2", "USD", line, "2", "9.50", UUID.randomUUID().toString()))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.lines[0].comparison").value("BELOW"));
        mvc.perform(get(BASE + "/{id}/invoice-reconciliation", id).header("Authorization", admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].invoicedQuantity").value("4"))
            .andExpect(jsonPath("$[0].exceedsReceived").value(true))
            .andExpect(jsonPath("$[0].exceedsOrdered").value(true));
        mvc.perform(get(BASE + "/{id}/invoices", id).header("Authorization", admin).param("size", "1"))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.totalPages").value(2));
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(6);

        mvc.perform(post(BASE + "/{id}/invoices/{invoiceId}/void", id, invoiceId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Incorrect invoice\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.voidReason").value("Incorrect invoice"));
        mvc.perform(get(BASE + "/{id}/invoice-reconciliation", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].invoicedQuantity").value("2"))
            .andExpect(jsonPath("$[0].exceedsOrdered").value(false));
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(6);
        assertThat(payments.count()).isEqualTo(paymentsBefore);
    }

    @Test
    void preventsDuplicateInvoicesSupportsSafeRetryAndKeepsVoidedHistory() throws Exception {
        long productId = product();
        JsonNode order = order(productId, "", "");
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        String key = UUID.randomUUID().toString();
        String request = invoice("A-1", "USD", line, "1", "0.00", key);
        long invoiceId = json(postJson(id, request).andExpect(status().isCreated())
            .andExpect(jsonPath("$.lines[0].comparison").value("UNKNOWN"))).get("id").asLong();
        postJson(id, request).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(invoiceId));
        postJson(id, invoice("A-1", "USD", line, "2", "0.00", key)).andExpect(status().isConflict());
        postJson(id, invoice("a-1", "USD", line, "1", "0.00", UUID.randomUUID().toString()))
            .andExpect(status().isConflict());
        mvc.perform(post(BASE + "/{id}/invoices/{invoiceId}/void", id, invoiceId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Correction\"}"))
            .andExpect(status().isOk());
        mvc.perform(post(BASE + "/{id}/invoices/{invoiceId}/void", id, invoiceId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Correction\"}"))
            .andExpect(status().isOk());
        mvc.perform(post(BASE + "/{id}/invoices/{invoiceId}/void", id, invoiceId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Different reason\"}"))
            .andExpect(status().isConflict());
        postJson(id, request).andExpect(status().isCreated()).andExpect(jsonPath("$.voidedAt").isNotEmpty());
        postJson(id, invoice("A-1", "USD", line, "1", "0.01", UUID.randomUUID().toString()))
            .andExpect(status().isCreated());
        mvc.perform(get(BASE + "/{id}/invoices", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.items[1].voidReason").value("Correction"));
    }

    @Test
    void validatesAuthorizationCurrenciesAndOrderLineOwnership() throws Exception {
        long productId = product();
        JsonNode order = order(productId, "\"costCurrency\":\"USD\",", "\"unitCost\":\"1.00\",");
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        long otherLine = order(product(), "", "").get("lines").get(0).get("id").asLong();
        String valid = invoice("INV", "EUR", line, "1", "1.00", UUID.randomUUID().toString());
        mvc.perform(get(BASE + "/{id}/invoices", id)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/{id}/invoices", id).header("Authorization", customer))
            .andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/{id}/invoices", id).header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content(valid))
            .andExpect(status().isForbidden());
        postJson(id, invoice("INV", "JPY", line, "1", "1.00", UUID.randomUUID().toString()))
            .andExpect(status().isBadRequest());
        postJson(id, invoice("INV", "USD", line, "1.5", "1.00", UUID.randomUUID().toString()))
            .andExpect(status().isBadRequest());
        postJson(id, invoice("INV", "USD", otherLine, "1", "1.00", UUID.randomUUID().toString()))
            .andExpect(status().isNotFound());
        postJson(id, valid).andExpect(status().isCreated())
            .andExpect(jsonPath("$.lines[0].comparison").value("CURRENCY_MISMATCH"));
        mvc.perform(get(BASE + "/{id}/invoices", id).header("Authorization", admin).param("size", "101"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void handlesMultipleLinesAndAmountsBeyondJavascriptIntegerPrecision() throws Exception {
        long firstProduct = product();
        long secondProduct = product();
        JsonNode order = json(mvc.perform(post(BASE).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplier\":\"Supplier\",\"costCurrency\":\"USD\",\"lines\":["
                    + "{\"productId\":" + firstProduct + ",\"quantity\":1,\"unitCost\":\"9999999999.99\"},"
                    + "{\"productId\":" + secondProduct + ",\"quantity\":1,\"unitCost\":\"1.00\"}]}"))
            .andExpect(status().isCreated()));
        long id = order.get("id").asLong();
        long firstLine = order.get("lines").get(0).get("id").asLong();
        long secondLine = order.get("lines").get(1).get("id").asLong();
        String key = UUID.randomUUID().toString();
        String first = "{\"orderLineId\":" + firstLine + ",\"quantity\":2147483647,\"unitCost\":\"9999999999.99\"}";
        String second = "{\"orderLineId\":" + secondLine + ",\"quantity\":1,\"unitCost\":\"1.00\"}";
        String request = "{\"requestKey\":\"" + key + "\",\"invoiceNumber\":\"LARGE\",\"invoiceDate\":\"2026-01-02\","
            + "\"currency\":\"USD\",\"lines\":[" + first + "," + second + "]}";
        String total = new BigDecimal("9999999999.99").multiply(BigDecimal.valueOf(Integer.MAX_VALUE))
            .add(BigDecimal.ONE).toPlainString();
        long invoiceId = json(postJson(id, request).andExpect(status().isCreated())
            .andExpect(jsonPath("$.subtotal").value(total))
            .andExpect(jsonPath("$.lines[0].comparison").value("MATCH"))).get("id").asLong();
        String reordered = "{\"requestKey\":\"" + key + "\",\"invoiceNumber\":\"LARGE\",\"invoiceDate\":\"2026-01-02\","
            + "\"currency\":\"USD\",\"lines\":[" + second + "," + first + "]}";
        postJson(id, reordered).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(invoiceId));
        String duplicate = "{\"requestKey\":\"" + UUID.randomUUID() + "\",\"invoiceNumber\":\"DUP\","
            + "\"invoiceDate\":\"2026-01-02\",\"currency\":\"USD\",\"lines\":[" + first + "," + first + "]}";
        postJson(id, duplicate).andExpect(status().isBadRequest());
        postJson(id, invoice("LARGE-2", "USD", firstLine, "2147483647", "0.00", UUID.randomUUID().toString()))
            .andExpect(status().isCreated());
        mvc.perform(get(BASE + "/{id}/invoice-reconciliation", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].invoicedQuantity").value("4294967294"))
            .andExpect(jsonPath("$[0].exceedsOrdered").value(true));
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].invoicedQuantity").value("4294967294"))
            .andExpect(jsonPath("$.items[0].estimatedUnitCost").value("9999999999.99"));
        assertThat(products.findById(firstProduct).orElseThrow().getStockQuantity()).isEqualTo(4);
    }

    @Test
    void discrepancyQueueAggregatesActiveInvoicesFiltersAndTracksReceiptsAndVoids() throws Exception {
        long pricedProduct = product();
        JsonNode priced = order(pricedProduct, "\"costCurrency\":\"USD\",", "\"unitCost\":\"10.00\",");
        long pricedId = priced.get("id").asLong();
        long pricedLine = priced.get("lines").get(0).get("id").asLong();
        receive(pricedId, pricedLine, 3);
        postJson(pricedId, invoice("LOW", "USD", pricedLine, "1", "9.00", UUID.randomUUID().toString()))
            .andExpect(status().isCreated());
        postJson(pricedId, invoice("HIGH", "USD", pricedLine, "1", "12.50", UUID.randomUUID().toString()))
            .andExpect(status().isCreated());
        postJson(pricedId, invoice("OTHER", "EUR", pricedLine, "1", "9.00", UUID.randomUUID().toString()))
            .andExpect(status().isCreated());

        JsonNode unknown = order(product(), "\"costCurrency\":\"USD\",", "");
        long unknownId = unknown.get("id").asLong();
        long unknownLine = unknown.get("lines").get(0).get("id").asLong();
        long unknownInvoice = json(postJson(unknownId,
            invoice("UNKNOWN", "EUR", unknownLine, "1", "1.00", UUID.randomUUID().toString()))
            .andExpect(status().isCreated())).get("id").asLong();

        JsonNode matched = order(product(), "\"costCurrency\":\"USD\",", "\"unitCost\":\"1.00\",");
        long matchedId = matched.get("id").asLong();
        long matchedLine = matched.get("lines").get(0).get("id").asLong();
        receive(matchedId, matchedLine, 3);
        postJson(matchedId, invoice("MATCH", "USD", matchedLine, "1", "1.00", UUID.randomUUID().toString()))
            .andExpect(status().isCreated());

        long paymentsBefore = payments.count();
        long movementsBefore = movements.findByProductId(pricedProduct, PageRequest.of(0, 10)).getTotalElements();
        int stockBefore = products.findById(pricedProduct).orElseThrow().getStockQuantity();
        mvc.perform(get("/admin/purchase-orders/invoice-discrepancies"))
            .andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        mvc.perform(get(BASE + "/invoice-discrepancies")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", customer))
            .andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin).param("type", "bad"))
            .andExpect(status().isBadRequest());
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin).param("size", "101"))
            .andExpect(status().isBadRequest());
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.items[0].orderId").value(unknownId))
            .andExpect(jsonPath("$.items[0].invoicedQuantity").value("1"))
            .andExpect(jsonPath("$.items[0].exceedsReceived").value(true))
            .andExpect(jsonPath("$.items[0].unknownEstimate").value(true))
            .andExpect(jsonPath("$.items[0].currencyMismatch").value(false))
            .andExpect(jsonPath("$.items[1].orderId").value(pricedId))
            .andExpect(jsonPath("$.items[1].invoicedQuantity").value("3"))
            .andExpect(jsonPath("$.items[1].exceedsReceived").value(false))
            .andExpect(jsonPath("$.items[1].belowEstimate").value(true))
            .andExpect(jsonPath("$.items[1].aboveEstimate").value(true))
            .andExpect(jsonPath("$.items[1].minComparableUnitCost").value("9.00"))
            .andExpect(jsonPath("$.items[1].maxComparableUnitCost").value("12.50"))
            .andExpect(jsonPath("$.items[1].currencyMismatch").value(true));
        for (String type : new String[] {"quantity", "price", "unknown", "currency"}) {
            long expectedId = type.equals("quantity") || type.equals("unknown") ? unknownId : pricedId;
            mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin).param("type", type))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].orderId").value(expectedId));
        }
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin).param("size", "1").param("page", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.items[0].orderId").value(pricedId));
        assertThat(payments.count()).isEqualTo(paymentsBefore);
        assertThat(products.findById(pricedProduct).orElseThrow().getStockQuantity()).isEqualTo(stockBefore);
        assertThat(movements.findByProductId(pricedProduct, PageRequest.of(0, 10)).getTotalElements())
            .isEqualTo(movementsBefore);

        receive(unknownId, unknownLine, 1);
        mvc.perform(post(BASE + "/{id}/cancel", unknownId).header("Authorization", admin))
            .andExpect(status().isOk());
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin).param("type", "quantity"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin).param("type", "unknown"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].orderStatus").value("CANCELLED"));
        mvc.perform(post(BASE + "/{id}/invoices/{invoiceId}/void", unknownId, unknownInvoice).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Correction\"}"))
            .andExpect(status().isOk());
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].orderId").value(pricedId));
    }

    @Test
    void reversingAReceiptReopensTheOrderAndUpdatesStockIncomingAndInvoiceDiscrepancies() throws Exception {
        long productId = product();
        JsonNode order = order(productId, "\"costCurrency\":\"USD\",", "\"unitCost\":\"10.00\",");
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        String original = "{\"requestKey\":\"" + UUID.randomUUID()
            + "\",\"lineId\":" + line + ",\"quantity\":3,\"expectedReceived\":0}";
        long receiptId = json(mvc.perform(post(BASE + "/{id}/receipts", id).header("Authorization", admin)
            .contentType(MediaType.APPLICATION_JSON).content(original)).andExpect(status().isOk())).get("id").asLong();
        postJson(id, invoice("INV", "USD", line, "2", "10.00", UUID.randomUUID().toString()))
            .andExpect(status().isCreated());
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        var product = products.findById(productId).orElseThrow();
        product.setReorderPoint(5);
        products.saveAndFlush(product);
        long alertGeneration = product.getLowStockAlertGeneration();
        long paymentsBefore = payments.count();
        reverse(id, receiptId, "{\"reason\":\"Incorrect quantity\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.reversedBy").isNotEmpty())
            .andExpect(jsonPath("$.reversedAt").isNotEmpty())
            .andExpect(jsonPath("$.reversalReason").value("Incorrect quantity"));
        reverse(id, receiptId, "{\"reason\":\"Incorrect quantity\"}").andExpect(status().isOk());
        reverse(id, receiptId, "{\"reason\":\"Other\"}").andExpect(status().isConflict());
        mvc.perform(post(BASE + "/{id}/receipts", id).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(original))
            .andExpect(status().isOk()).andExpect(jsonPath("$.reversalReason").value("Incorrect quantity"));
        mvc.perform(get(BASE + "/{id}", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"))
            .andExpect(jsonPath("$.lines[0].receivedQuantity").value(0));
        mvc.perform(get(BASE + "/incoming").header("Authorization", admin).param("productId", String.valueOf(productId)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].remainingQuantity").value(3));
        mvc.perform(get(BASE + "/invoice-discrepancies").header("Authorization", admin).param("type", "quantity"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].exceedsReceived").value(true));
        mvc.perform(get(BASE + "/{id}/receipts", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].reversalReason").value("Incorrect quantity"));
        var reversed = movements.findByProductId(productId, PageRequest.of(0, 20)).getContent().stream()
            .filter(m -> m.getReason() == com.example.commerce.entity.InventoryMovementReason.PURCHASE_RECEIPT_REVERSED).toList();
        assertThat(reversed).hasSize(1);
        assertThat(reversed.getFirst().getPurchaseOrderReceiptId()).isEqualTo(receiptId);
        assertThat(reversed.getFirst().getPurchaseOrderId()).isEqualTo(id);
        assertThat(reversed.getFirst().getPreviousStock()).isEqualTo(7);
        assertThat(reversed.getFirst().getNewStock()).isEqualTo(4);
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(4);
        assertThat(products.findById(productId).orElseThrow().getLowStockAlertGeneration()).isEqualTo(alertGeneration + 1);
        assertThat(payments.count()).isEqualTo(paymentsBefore);
    }

    @Test
    void reversingOneOfSeveralReceiptsLeavesOtherReceiptsIntact() throws Exception {
        long productId = product();
        JsonNode order = order(productId, "", "");
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        receive(id, line, 1);
        long second = json(mvc.perform(post(BASE + "/{id}/receipts", id).header("Authorization", admin)
            .contentType(MediaType.APPLICATION_JSON).content("{\"requestKey\":\"" + UUID.randomUUID()
                + "\",\"lineId\":" + line + ",\"quantity\":2,\"expectedReceived\":1}"))
            .andExpect(status().isOk())).get("id").asLong();
        reverse(id, second, "{\"reason\":\"Correction\"}").andExpect(status().isOk());
        mvc.perform(get(BASE + "/{id}", id).header("Authorization", admin))
            .andExpect(jsonPath("$.status").value("PARTIALLY_RECEIVED"))
            .andExpect(jsonPath("$.lines[0].receivedQuantity").value(1));
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(5);
    }

    @Test
    void reversalOnCancelledOrderStaysClosedAndNeverRestoresIncoming() throws Exception {
        long productId = product();
        JsonNode order = order(productId, "", "");
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        long receiptId = json(mvc.perform(post(BASE + "/{id}/receipts", id).header("Authorization", admin)
            .contentType(MediaType.APPLICATION_JSON).content("{\"requestKey\":\"" + UUID.randomUUID()
                + "\",\"lineId\":" + line + ",\"quantity\":2,\"expectedReceived\":0}"))
            .andExpect(status().isOk())).get("id").asLong();
        mvc.perform(post(BASE + "/{id}/cancel", id).header("Authorization", admin)).andExpect(status().isOk());
        reverse(id, receiptId, "{\"reason\":\"Entered twice\"}").andExpect(status().isOk());
        mvc.perform(get(BASE + "/{id}", id).header("Authorization", admin))
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.lines[0].receivedQuantity").value(0));
        mvc.perform(get(BASE + "/incoming").header("Authorization", admin).param("productId", String.valueOf(productId)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(4);
    }

    @Test
    void reversalRejectsInsufficientStockChangedSkusAndUnauthorizedRequestsWithoutChanges() throws Exception {
        long productId = product();
        JsonNode order = order(productId, "", "");
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        long receiptId = json(mvc.perform(post(BASE + "/{id}/receipts", id).header("Authorization", admin)
            .contentType(MediaType.APPLICATION_JSON).content("{\"requestKey\":\"" + UUID.randomUUID()
                + "\",\"lineId\":" + line + ",\"quantity\":3,\"expectedReceived\":0}"))
            .andExpect(status().isOk())).get("id").asLong();
        String url = BASE + "/" + id + "/receipts/" + receiptId + "/reverse";
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Error\"}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(post(url).header("Authorization", customer).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Error\"}"))
            .andExpect(status().isForbidden());
        reverse(id, receiptId, "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        reverse(id + 1000000, receiptId, "{\"reason\":\"Error\"}").andExpect(status().isNotFound());
        reverse(id, receiptId + 1000000, "{\"reason\":\"Error\"}").andExpect(status().isNotFound());
        var product = products.findById(productId).orElseThrow();
        product.setStockQuantity(2);
        products.saveAndFlush(product);
        reverse(id, receiptId, "{\"reason\":\"Error\"}").andExpect(status().isConflict());
        product.setStockQuantity(7);
        product.setSku("CHANGED-" + UUID.randomUUID());
        products.saveAndFlush(product);
        reverse(id, receiptId, "{\"reason\":\"Error\"}").andExpect(status().isConflict());
        mvc.perform(get(BASE + "/{id}", id).header("Authorization", admin))
            .andExpect(jsonPath("$.status").value("RECEIVED"))
            .andExpect(jsonPath("$.lines[0].receivedQuantity").value(3));
        mvc.perform(get(BASE + "/{id}/receipts", id).header("Authorization", admin))
            .andExpect(jsonPath("$.items[0].reversedAt").doesNotExist());
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(7);
        products.delete(product);
        products.flush();
        reverse(id, receiptId, "{\"reason\":\"Error\"}").andExpect(status().isConflict());
    }

    private ResultActions reverse(long orderId, long receiptId, String request) throws Exception {
        return mvc.perform(post(BASE + "/{id}/receipts/{receiptId}/reverse", orderId, receiptId)
            .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(request));
    }

    private void receive(long orderId, long line, int quantity) throws Exception {
        mvc.perform(post(BASE + "/{id}/receipts", orderId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestKey\":\"" + UUID.randomUUID()
                    + "\",\"lineId\":" + line + ",\"quantity\":" + quantity + ",\"expectedReceived\":0}"))
            .andExpect(status().isOk());
    }

    private long product() {
        Product product = new Product();
        product.setSku("INVOICE-" + UUID.randomUUID());
        product.setName("Invoice item");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(4);
        return products.saveAndFlush(product).getId();
    }

    private JsonNode order(long productId, String orderFields, String lineFields) throws Exception {
        return json(mvc.perform(post(BASE).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"supplier\":\"Supplier\"," + orderFields + "\"lines\":[{" + lineFields
                + "\"productId\":" + productId + ",\"quantity\":3}]}"))
            .andExpect(status().isCreated()));
    }

    private String invoice(String number, String currency, long line, String quantity, String cost, String key) {
        return "{\"requestKey\":\"" + key + "\",\"invoiceNumber\":\"" + number
            + "\",\"invoiceDate\":\"2026-12-30\",\"currency\":\"" + currency
            + "\",\"lines\":[{\"orderLineId\":" + line + ",\"quantity\":" + quantity
            + ",\"unitCost\":\"" + cost + "\"}]}";
    }

    private ResultActions postJson(long orderId, String body) throws Exception {
        return mvc.perform(post(BASE + "/{id}/invoices", orderId).header("Authorization", admin)
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String token(Role role) {
        User user = new User();
        user.setEmail("invoice-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return "Bearer " + jwt.generateToken(users.saveAndFlush(user));
    }
}
