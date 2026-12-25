package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.commerce.dto.PurchaseOrderDTO;
import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.AbandonedCartReminderService;
import com.example.commerce.service.EmailNotificationDispatcher;
import com.example.commerce.service.GiftRegistryEventReminderService;
import com.example.commerce.service.NotificationOutboxService;
import com.example.commerce.service.PurchaseOrderOverdueAlertService;
import com.example.commerce.service.PurchaseOrderFollowUpAlertService;
import com.example.commerce.service.PurchaseOrderService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:purchase_overdue_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
class PurchaseOrderOverdueAlertIntegrationTest {
    @Autowired PurchaseOrderOverdueAlertService alerts;
    @Autowired PurchaseOrderService purchases;
    @Autowired NotificationOutboxService worker;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired ProductRepository products;
    @Autowired UserRepository users;
    User admin;
    User customer;
    LocalDate today;

    @BeforeEach
    void setUp() {
        admin = user(Role.ADMIN);
        customer = user(Role.CUSTOMER);
        today = LocalDate.now(ZoneOffset.UTC);
        SecurityContextHolder.getContext().setAuthentication(
            new TestingAuthenticationToken(admin.getEmail(), null, "ROLE_ADMIN"));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void queuesOncePerAdminOnlyForOpenOverdueOrdersAndRetainsPartialReceipts() {
        User otherAdmin = user(Role.ADMIN);
        var overdue = create(today.minusDays(1));
        var dueToday = create(today);
        var future = create(today.plusDays(1));
        var undated = create(null);
        receive(overdue, 0, 1);
        alerts.scan(today);
        var entry = outbox.findByEventKey(key(overdue.id(), 0, admin)).orElseThrow();
        assertThat(entry.getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
        assertThat(entry.getRecipientEmail()).isEqualTo(admin.getEmail());
        assertThat(entry.getBodyText()).contains(today.minusDays(1).toString(),
            "/admin/purchase-orders?orderId=" + overdue.id());
        assertThat(outbox.findByEventKey(key(overdue.id(), 0, otherAdmin))).isPresent();
        assertThat(outbox.findByEventKey(key(overdue.id(), 0, customer))).isEmpty();
        for (var order : List.of(dueToday, future, undated)) {
            assertThat(outbox.findByEventKey(key(order.id(), 0, admin))).isEmpty();
        }
        Long originalId = entry.getId();
        alerts.scan(today);
        assertThat(outbox.findByEventKey(key(overdue.id(), 0, admin)).orElseThrow().getId()).isEqualTo(originalId);
        assertThat(alerts.isCurrentAlert(entry, today)).isTrue();
        receive(overdue, 1, 1);
        assertThat(outbox.findById(originalId).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(alerts.isCurrentAlert(entry, today)).isFalse();
    }

    @Test
    void reschedulingCancelsPendingAlertsAndCreatesANewGenerationEvenWhenDateReturns() {
        LocalDate oldDate = today.minusDays(5);
        var order = create(oldDate);
        alerts.scan(today);
        var old = outbox.findByEventKey(key(order.id(), 0, admin)).orElseThrow();
        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(true, oldDate, oldDate));
        assertThat(outbox.findById(old.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(true, oldDate, today.plusDays(1)));
        assertThat(outbox.findById(old.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(alerts.isCurrentAlert(old, today)).isFalse();
        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(true, today.plusDays(1), oldDate));
        alerts.scan(today);
        var replacement = outbox.findByEventKey(key(order.id(), 2, admin)).orElseThrow();
        assertThat(alerts.isCurrentAlert(old, today)).isFalse();
        assertThat(alerts.isCurrentAlert(replacement, today)).isTrue();
        purchases.cancel(order.id());
        assertThat(outbox.findById(replacement.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
    }

    @Test
    void dispatcherSuppressesAClaimedAlertWhenItsOrderWasChanged() {
        var order = create(today.minusDays(1));
        alerts.scan(today);
        var entry = outbox.findByEventKey(key(order.id(), 0, admin)).orElseThrow();
        Instant now = Instant.now().plusSeconds(1);
        var claim = worker.claim(entry.getId(), now, now.plusSeconds(300)).orElseThrow();
        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(false, today.minusDays(1), null));
        assertThat(alerts.isCurrentAlert(claim, today)).isFalse();

        var dispatcherOutbox = mock(NotificationOutboxService.class);
        var mail = mock(JavaMailSender.class);
        when(dispatcherOutbox.findDueIds(any())).thenReturn(List.of(claim.getId()));
        when(dispatcherOutbox.claim(eq(claim.getId()), any(), any())).thenReturn(Optional.of(claim));
        when(dispatcherOutbox.cancelClaimedPurchaseOrderAlert(claim)).thenReturn(true);
        var dispatcher = new EmailNotificationDispatcher(dispatcherOutbox,
            mock(AbandonedCartReminderService.class), mock(GiftRegistryEventReminderService.class),
            alerts, mock(PurchaseOrderFollowUpAlertService.class), mail, "no-reply@example.com");
        dispatcher.dispatchPending();
        verify(dispatcherOutbox).cancelClaimedPurchaseOrderAlert(claim);
        verify(mail, never()).send(any(SimpleMailMessage.class));
        assertThat(worker.cancelClaimedPurchaseOrderAlert(claim)).isTrue();
        assertThat(outbox.findById(entry.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
    }

    @Test
    void dispatcherSendsACurrentAlertAndRejectsAnAdminWhoLostAccess() {
        var order = create(today.minusDays(1));
        alerts.scan(today);
        var entry = outbox.findByEventKey(key(order.id(), 0, admin)).orElseThrow();
        var dispatcherOutbox = mock(NotificationOutboxService.class);
        var mail = mock(JavaMailSender.class);
        when(dispatcherOutbox.findDueIds(any())).thenReturn(List.of(entry.getId()));
        when(dispatcherOutbox.claim(eq(entry.getId()), any(), any())).thenReturn(Optional.of(entry));
        when(dispatcherOutbox.markSent(eq(entry), any())).thenReturn(true);
        when(dispatcherOutbox.cancelClaimedPurchaseOrderAlert(entry)).thenReturn(true);
        var dispatcher = new EmailNotificationDispatcher(dispatcherOutbox,
            mock(AbandonedCartReminderService.class), mock(GiftRegistryEventReminderService.class),
            alerts, mock(PurchaseOrderFollowUpAlertService.class), mail, "no-reply@example.com");
        dispatcher.dispatchPending();
        verify(mail).send(any(SimpleMailMessage.class));
        verify(dispatcherOutbox).markSent(eq(entry), any());

        admin.setRole(Role.CUSTOMER);
        users.saveAndFlush(admin);
        dispatcher.dispatchPending();
        verify(mail, times(1)).send(any(SimpleMailMessage.class));
        verify(dispatcherOutbox).cancelClaimedPurchaseOrderAlert(entry);
    }

    @Test
    void reschedulingCancelsFailedAlertsBeforeManualRetry() {
        var order = create(today.minusDays(1));
        alerts.scan(today);
        var entry = outbox.findByEventKey(key(order.id(), 0, admin)).orElseThrow();
        entry.setStatus(NotificationOutboxStatus.FAILED);
        outbox.saveAndFlush(entry);
        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(false, today.minusDays(1), null));
        assertThat(outbox.findById(entry.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
    }

    @Test
    void concurrentScansDoNotCreateDuplicateAlerts() throws Exception {
        var order = create(today.minusDays(1));
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> { start.await(); return alerts.scan(today); });
            var second = executor.submit(() -> { start.await(); return alerts.scan(today); });
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
            assertThat(outbox.findByEventKey(key(order.id(), 0, admin))).isPresent();
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private PurchaseOrderDTO create(LocalDate date) {
        Product product = new Product();
        product.setSku("OVERDUE-" + UUID.randomUUID());
        product.setName("Purchase SKU");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(1);
        long productId = products.saveAndFlush(product).getId();
        return purchases.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(productId, BigDecimal.valueOf(2))), date));
    }

    private void receive(PurchaseOrderDTO order, int expected, int amount) {
        purchases.receive(order.id(), new PurchaseOrderDTO.ReceiveRequest(order.lines().getFirst().id(),
            UUID.randomUUID().toString(), BigDecimal.valueOf(expected), BigDecimal.valueOf(amount)));
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("overdue-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String key(long orderId, long generation, User recipient) {
        return "purchase-overdue:" + orderId + ":" + generation + ":" + recipient.getId();
    }
}
