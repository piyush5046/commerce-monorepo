package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import com.example.commerce.dto.PurchaseOrderDTO;
import com.example.commerce.dto.PurchaseOrderInvoiceDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.repository.PurchaseOrderReceiptRepository;
import com.example.commerce.service.PurchaseOrderService;
import com.example.commerce.service.PurchaseOrderInvoiceService;
import com.example.commerce.service.StockAlertService;
import com.example.commerce.service.LowStockAlertService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:purchase_order_race;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
class PurchaseOrderConcurrencyIntegrationTest {
    @Autowired ProductRepository products;
    @Autowired PurchaseOrderReceiptRepository receipts;
    @Autowired InventoryMovementRepository movements;
    @Autowired PurchaseOrderService service;
    @Autowired PurchaseOrderInvoiceService invoices;
    @MockitoSpyBean StockAlertService stockAlerts;
    @MockitoSpyBean LowStockAlertService lowStockAlerts;

    @AfterEach
    void clearAuthentication() { SecurityContextHolder.clearContext(); }

    @Test
    void simultaneousRetriesAndStaleReceiptsNeverDoubleStock() throws Exception {
        authenticate();
        Product product = new Product();
        product.setSku("PO-RACE-" + UUID.randomUUID());
        product.setName("Race product");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(0);
        long productId = products.saveAndFlush(product).getId();
        var order = service.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(productId, BigDecimal.TEN)), null));
        long line = order.lines().getFirst().id();
        String key = UUID.randomUUID().toString();
        var request = new PurchaseOrderDTO.ReceiveRequest(line, key, BigDecimal.ZERO, BigDecimal.valueOf(3));
        var executor = Executors.newFixedThreadPool(2);
        try {
            var ready = new CountDownLatch(2);
            var start = new CountDownLatch(1);
            var first = executor.submit(() -> receive(order.id(), request, ready, start));
            var second = executor.submit(() -> receive(order.id(), request, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
            assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(3);

            var staleReady = new CountDownLatch(2);
            var staleStart = new CountDownLatch(1);
            var left = new PurchaseOrderDTO.ReceiveRequest(line, UUID.randomUUID().toString(),
                BigDecimal.valueOf(3), BigDecimal.valueOf(2));
            var right = new PurchaseOrderDTO.ReceiveRequest(line, UUID.randomUUID().toString(),
                BigDecimal.valueOf(3), BigDecimal.valueOf(2));
            var third = executor.submit(() -> receive(order.id(), left, staleReady, staleStart));
            var fourth = executor.submit(() -> receive(order.id(), right, staleReady, staleStart));
            assertThat(staleReady.await(5, TimeUnit.SECONDS)).isTrue();
            staleStart.countDown();
            assertThat(List.of(third.get(15, TimeUnit.SECONDS), fourth.get(15, TimeUnit.SECONDS)))
                .filteredOn(result -> result > 0).hasSize(1);
            assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(5);
            assertThat(receipts.findByPurchaseOrderId(order.id(), PageRequest.of(0, 20)).getTotalElements()).isEqualTo(2);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void simultaneousReceiptReversalRetriesSubtractStockOnlyOnce() throws Exception {
        authenticate();
        Product product = new Product();
        product.setSku("PO-REVERSE-RACE-" + UUID.randomUUID());
        product.setName("Race product");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(0);
        long productId = products.saveAndFlush(product).getId();
        var order = service.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(productId, BigDecimal.TEN)), null));
        var receipt = service.receive(order.id(), new PurchaseOrderDTO.ReceiveRequest(order.lines().getFirst().id(),
            UUID.randomUUID().toString(), BigDecimal.ZERO, BigDecimal.valueOf(3)));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> reverse(order.id(), receipt.id(), ready, start));
            var second = executor.submit(() -> reverse(order.id(), receipt.id(), ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(receipt.id());
            assertThat(second.get(15, TimeUnit.SECONDS)).isEqualTo(receipt.id());
            assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isZero();
            assertThat(service.get(order.id()).lines().getFirst().receivedQuantity()).isZero();
            assertThat(movements.findByProductId(productId, PageRequest.of(0, 20)).getContent().stream()
                .filter(m -> m.getReason() == com.example.commerce.entity.InventoryMovementReason.PURCHASE_RECEIPT_REVERSED))
                .hasSize(1);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void reversalRollsBackWhenTheStockAlertFails() {
        authenticate();
        Product product = new Product();
        product.setSku("PO-REVERSE-ROLLBACK-" + UUID.randomUUID());
        product.setName("Rollback product");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(0);
        long productId = products.saveAndFlush(product).getId();
        var order = service.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(productId, BigDecimal.valueOf(3))), null));
        var receipt = service.receive(order.id(), new PurchaseOrderDTO.ReceiveRequest(order.lines().getFirst().id(),
            UUID.randomUUID().toString(), BigDecimal.ZERO, BigDecimal.valueOf(3)));
        LowStockAlertService target = AopTestUtils.getUltimateTargetObject(lowStockAlerts);
        doThrow(new IllegalStateException("alert failure")).when(target).stockChanged(any(Product.class), eq(3));
        assertThatThrownBy(() -> service.reverseReceipt(order.id(), receipt.id(),
            new PurchaseOrderDTO.ReverseReceiptRequest("Correction"))).isInstanceOf(IllegalStateException.class);
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(3);
        assertThat(service.get(order.id()).lines().getFirst().receivedQuantity()).isEqualTo(3);
        assertThat(receipts.findByPurchaseOrderIdAndId(order.id(), receipt.id()).orElseThrow().getReversedAt()).isNull();
        assertThat(movements.findByProductId(productId, PageRequest.of(0, 20)).getTotalElements()).isEqualTo(1);
    }

    private long reverse(long orderId, long receiptId, CountDownLatch ready, CountDownLatch start)
        throws InterruptedException {
        authenticate();
        try {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
            return service.reverseReceipt(orderId, receiptId, new PurchaseOrderDTO.ReverseReceiptRequest("Correction")).id();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void simultaneousReminderChangesRejectTheStaleUpdate() throws Exception {
        authenticate();
        Product product = new Product();
        product.setSku("PO-REMINDER-RACE-" + UUID.randomUUID());
        product.setName("Reminder race product");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(0);
        long productId = products.saveAndFlush(product).getId();
        var order = service.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(productId, BigDecimal.ONE)), null));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> updateReminder(order.id(), LocalDate.of(2030, 1, 1), ready, start));
            var second = executor.submit(() -> updateReminder(order.id(), LocalDate.of(2030, 1, 2), ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(true, false);
            assertThat(service.get(order.id()).nextFollowUpDate())
                .isIn(LocalDate.of(2030, 1, 1), LocalDate.of(2030, 1, 2));
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void simultaneousInvoiceRetriesAndDuplicateNumbersAreSerialized() throws Exception {
        authenticate();
        Product product = new Product();
        product.setSku("INVOICE-RACE-" + UUID.randomUUID());
        product.setName("Invoice race product");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(0);
        long productId = products.saveAndFlush(product).getId();
        var order = service.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(productId, BigDecimal.TEN)), null));
        var line = new PurchaseOrderInvoiceDTO.CreateLine(order.lines().getFirst().id(), BigDecimal.ONE, BigDecimal.TEN);
        var request = new PurchaseOrderInvoiceDTO.CreateRequest(UUID.randomUUID().toString(), "INV-1",
            LocalDate.of(2026, 1, 1), "USD", List.of(line));
        var executor = Executors.newFixedThreadPool(2);
        try {
            var ready = new CountDownLatch(2);
            var start = new CountDownLatch(1);
            var first = executor.submit(() -> recordInvoice(order.id(), request, ready, start));
            var second = executor.submit(() -> recordInvoice(order.id(), request, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS)).isPositive();

            var duplicateReady = new CountDownLatch(2);
            var duplicateStart = new CountDownLatch(1);
            var left = new PurchaseOrderInvoiceDTO.CreateRequest(UUID.randomUUID().toString(), "INV-2",
                LocalDate.of(2026, 1, 1), "USD", List.of(line));
            var right = new PurchaseOrderInvoiceDTO.CreateRequest(UUID.randomUUID().toString(), "inv-2",
                LocalDate.of(2026, 1, 1), "USD", List.of(line));
            var third = executor.submit(() -> recordInvoice(order.id(), left, duplicateReady, duplicateStart));
            var fourth = executor.submit(() -> recordInvoice(order.id(), right, duplicateReady, duplicateStart));
            assertThat(duplicateReady.await(5, TimeUnit.SECONDS)).isTrue();
            duplicateStart.countDown();
            assertThat(List.of(third.get(15, TimeUnit.SECONDS), fourth.get(15, TimeUnit.SECONDS)))
                .filteredOn(result -> result > 0).hasSize(1);
            assertThat(invoices.list(order.id(), PageRequest.of(0, 20)).getTotalElements()).isEqualTo(2);
            assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isZero();
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private long recordInvoice(long id, PurchaseOrderInvoiceDTO.CreateRequest request,
                               CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        authenticate();
        try {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
            try {
                return invoices.create(id, request).id();
            } catch (ResponseStatusException error) {
                if (error.getStatusCode().value() != 409) throw error;
                return -1;
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private boolean updateReminder(long id, LocalDate date, CountDownLatch ready, CountDownLatch start)
        throws InterruptedException {
        authenticate();
        try {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
            try {
                service.updateFollowUpReminder(id, new PurchaseOrderDTO.FollowUpReminderUpdate(true, null, date));
                return true;
            } catch (ResponseStatusException error) {
                if (error.getStatusCode().value() != 409) throw error;
                return false;
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void rollsBackStockMovementAndReceiptIfNotificationFails() {
        authenticate();
        Product product = new Product();
        product.setSku("PO-ROLLBACK-" + UUID.randomUUID());
        product.setName("Rollback product");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(0);
        long productId = products.saveAndFlush(product).getId();
        var order = service.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(productId, BigDecimal.TEN)), null));
        doThrow(new IllegalStateException("notification failure")).when(stockAlerts).notifyBackInStock(productId);
        var request = new PurchaseOrderDTO.ReceiveRequest(order.lines().getFirst().id(), UUID.randomUUID().toString(),
            BigDecimal.ZERO, BigDecimal.ONE);

        assertThatThrownBy(() -> service.receive(order.id(), request)).isInstanceOf(IllegalStateException.class);
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isZero();
        assertThat(service.get(order.id()).status()).isEqualTo(com.example.commerce.entity.PurchaseOrderStatus.OPEN);
        assertThat(movements.findByProductId(productId, PageRequest.of(0, 20)).getTotalElements()).isZero();
        assertThat(receipts.findByPurchaseOrderId(order.id(), PageRequest.of(0, 20)).getTotalElements()).isZero();
    }

    private long receive(long id, PurchaseOrderDTO.ReceiveRequest request, CountDownLatch ready, CountDownLatch start)
        throws InterruptedException {
        authenticate();
        try {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
            try {
                return service.receive(id, request).id();
            } catch (ResponseStatusException error) {
                if (error.getStatusCode().value() != 409) throw error;
                return -1;
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(
            new TestingAuthenticationToken("po-admin@example.com", null, "ROLE_ADMIN"));
    }
}
