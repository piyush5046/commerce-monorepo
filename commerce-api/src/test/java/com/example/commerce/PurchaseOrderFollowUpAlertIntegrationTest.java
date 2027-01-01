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
import com.example.commerce.repository.PurchaseOrderRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.AbandonedCartReminderService;
import com.example.commerce.service.EmailNotificationDispatcher;
import com.example.commerce.service.GiftRegistryEventReminderService;
import com.example.commerce.service.NotificationOutboxService;
import com.example.commerce.service.PurchaseOrderFollowUpAlertService;
import com.example.commerce.service.PurchaseOrderFollowUpAlertScheduler;
import com.example.commerce.service.PurchaseOrderOverdueAlertService;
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
import org.springframework.context.ApplicationContext;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:purchase_follow_up_alert_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
class PurchaseOrderFollowUpAlertIntegrationTest {
    @Autowired PurchaseOrderFollowUpAlertService alerts;
    @Autowired PurchaseOrderOverdueAlertService overdueAlerts;
    @Autowired PurchaseOrderService purchases;
    @Autowired NotificationOutboxService worker;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired PurchaseOrderRepository orders;
    @Autowired ProductRepository products;
    @Autowired UserRepository users;
    @Autowired ApplicationContext context;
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
    void clearAuthentication() { SecurityContextHolder.clearContext(); }

    @Test
    void queuesOnceForEachAdminOnOrAfterDueDateIncludingExistingReminders() {
        assertThat(context.getBeansOfType(PurchaseOrderFollowUpAlertScheduler.class)).isEmpty();
        var dueToday = create();
        var partial = create();
        var future = create();
        var undated = create();
        var old = orders.findById(dueToday.id()).orElseThrow();
        old.setNextFollowUpDate(today);
        orders.saveAndFlush(old);
        purchases.addFollowUp(dueToday.id(), new PurchaseOrderDTO.FollowUpRequest("Private note"));
        reminder(partial.id(), null, today.minusDays(1));
        reminder(future.id(), null, today.plusDays(1));
        receive(partial, 0, 1);
        alerts.scan(today);

        var entry = outbox.findByEventKey(key(dueToday.id(), 0, admin)).orElseThrow();
        assertThat(entry.getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
        assertThat(entry.getRecipientEmail()).isEqualTo(admin.getEmail());
        assertThat(entry.getBodyText()).contains(today.toString(),
            "/admin/purchase-orders?orderId=" + dueToday.id(), "does not contact the supplier");
        assertThat(entry.getBodyText()).doesNotContain("Private note");
        assertThat(products.findById(dueToday.lines().getFirst().productId()).orElseThrow().getStockQuantity())
            .isEqualTo(1);
        assertThat(outbox.findByEventKey(key(partial.id(), 1, admin))).isPresent();
        assertThat(outbox.findByEventKey(key(future.id(), 1, admin))).isEmpty();
        assertThat(outbox.findByEventKey(key(undated.id(), 0, admin))).isEmpty();
        assertThat(outbox.findByEventKey(key(dueToday.id(), 0, customer))).isEmpty();
        Long originalId = entry.getId();
        assertThat(alerts.isCurrentAlert(entry, today)).isTrue();
        alerts.scan(today);
        assertThat(outbox.findByEventKey(key(dueToday.id(), 0, admin)).orElseThrow().getId()).isEqualTo(originalId);
        User laterAdmin = user(Role.ADMIN);
        alerts.scan(today);
        assertThat(outbox.findByEventKey(key(dueToday.id(), 0, laterAdmin))).isPresent();

        receive(partial, 1, 1);
        assertThat(outbox.findByEventKey(key(partial.id(), 1, admin)).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.CANCELLED);
    }

    @Test
    void revisionsCancelOldAlertsAndDoNotAffectOverdueAlerts() {
        var order = create();
        LocalDate oldDate = today.minusDays(2);
        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(true, null, oldDate));
        reminder(order.id(), null, oldDate);
        overdueAlerts.scan(today);
        alerts.scan(today);
        var overdue = outbox.findByEventKey("purchase-overdue:" + order.id() + ":1:" + admin.getId()).orElseThrow();
        var old = outbox.findByEventKey(key(order.id(), 1, admin)).orElseThrow();

        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(true, oldDate, today.plusDays(2)));
        assertThat(outbox.findById(old.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(true, today.plusDays(2), oldDate));
        overdueAlerts.scan(today);
        overdue = outbox.findByEventKey("purchase-overdue:" + order.id() + ":3:" + admin.getId()).orElseThrow();
        reminder(order.id(), oldDate, oldDate);
        purchases.addFollowUp(order.id(), new PurchaseOrderDTO.FollowUpRequest("Called supplier"));
        assertThat(outbox.findById(old.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
        reminder(order.id(), oldDate, today.plusDays(1));
        assertThat(outbox.findById(old.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(outbox.findById(overdue.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
        reminder(order.id(), today.plusDays(1), oldDate);
        alerts.scan(today);
        var replacement = outbox.findByEventKey(key(order.id(), 3, admin)).orElseThrow();
        assertThat(alerts.isCurrentAlert(old, today)).isFalse();
        assertThat(alerts.isCurrentAlert(replacement, today)).isTrue();
        purchases.cancel(order.id());
        assertThat(outbox.findById(replacement.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(outbox.findById(overdue.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(alerts.isCurrentAlert(replacement, today)).isFalse();
    }

    @Test
    void reopeningReceivedOrderAfterReversalStartsNewAlertGenerations() {
        var order = create();
        LocalDate oldDate = today.minusDays(1);
        purchases.updateArrival(order.id(), new PurchaseOrderDTO.ArrivalUpdate(true, null, oldDate));
        reminder(order.id(), null, oldDate);
        overdueAlerts.scan(today);
        alerts.scan(today);
        var oldOverdue = outbox.findByEventKey("purchase-overdue:" + order.id() + ":1:" + admin.getId()).orElseThrow();
        var oldFollowUp = outbox.findByEventKey(key(order.id(), 1, admin)).orElseThrow();
        var receipt = purchases.receive(order.id(), new PurchaseOrderDTO.ReceiveRequest(order.lines().getFirst().id(),
            UUID.randomUUID().toString(), BigDecimal.ZERO, BigDecimal.valueOf(2)));
        assertThat(outbox.findById(oldOverdue.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(outbox.findById(oldFollowUp.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
        purchases.reverseReceipt(order.id(), receipt.id(), new PurchaseOrderDTO.ReverseReceiptRequest("Correction"));
        assertThat(purchases.get(order.id()).status()).isEqualTo(com.example.commerce.entity.PurchaseOrderStatus.OPEN);
        overdueAlerts.scan(today);
        alerts.scan(today);
        assertThat(overdueAlerts.isCurrentAlert(oldOverdue, today)).isFalse();
        assertThat(alerts.isCurrentAlert(oldFollowUp, today)).isFalse();
        assertThat(outbox.findByEventKey("purchase-overdue:" + order.id() + ":2:" + admin.getId())).isPresent();
        assertThat(outbox.findByEventKey(key(order.id(), 2, admin))).isPresent();
    }

    @Test
    void clearingCancelsFailedAlertsAndDispatcherSuppressesStaleClaims() {
        var order = create();
        reminder(order.id(), null, today);
        alerts.scan(today);
        var entry = outbox.findByEventKey(key(order.id(), 1, admin)).orElseThrow();
        Instant now = Instant.now().plusSeconds(1);
        var claim = worker.claim(entry.getId(), now, now.plusSeconds(300)).orElseThrow();
        User another = user(Role.ADMIN);
        alerts.scan(today);
        var failed = outbox.findByEventKey(key(order.id(), 1, another)).orElseThrow();
        failed.setStatus(NotificationOutboxStatus.FAILED);
        outbox.saveAndFlush(failed);
        reminder(order.id(), today, null);
        assertThat(outbox.findById(failed.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
        assertThat(alerts.isCurrentAlert(claim, today)).isFalse();

        var dispatcherOutbox = mock(NotificationOutboxService.class);
        var mail = mock(JavaMailSender.class);
        when(dispatcherOutbox.findDueIds(any())).thenReturn(List.of(claim.getId()));
        when(dispatcherOutbox.claim(eq(claim.getId()), any(), any())).thenReturn(Optional.of(claim));
        when(dispatcherOutbox.cancelClaimedPurchaseOrderAlert(claim)).thenReturn(true);
        dispatcher(dispatcherOutbox, mail).dispatchPending();
        verify(dispatcherOutbox).cancelClaimedPurchaseOrderAlert(claim);
        verify(mail, never()).send(any(SimpleMailMessage.class));
        assertThat(worker.cancelClaimedPurchaseOrderAlert(claim)).isTrue();
        assertThat(outbox.findById(entry.getId()).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED);
    }

    @Test
    void dispatcherSendsCurrentAlertAndSuppressesFormerAdmins() {
        var order = create();
        reminder(order.id(), null, today);
        alerts.scan(today);
        var entry = outbox.findByEventKey(key(order.id(), 1, admin)).orElseThrow();
        var dispatcherOutbox = mock(NotificationOutboxService.class);
        var mail = mock(JavaMailSender.class);
        when(dispatcherOutbox.findDueIds(any())).thenReturn(List.of(entry.getId()));
        when(dispatcherOutbox.claim(eq(entry.getId()), any(), any())).thenReturn(Optional.of(entry));
        when(dispatcherOutbox.markSent(eq(entry), any())).thenReturn(true);
        when(dispatcherOutbox.cancelClaimedPurchaseOrderAlert(entry)).thenReturn(true);
        var dispatcher = dispatcher(dispatcherOutbox, mail);
        dispatcher.dispatchPending();
        verify(mail).send(any(SimpleMailMessage.class));
        verify(dispatcherOutbox).markSent(eq(entry), any());
        String oldEmail = admin.getEmail();
        admin.setEmail("changed-" + UUID.randomUUID() + "@example.com");
        users.saveAndFlush(admin);
        assertThat(alerts.isCurrentAlert(entry, today)).isFalse();
        admin.setEmail(oldEmail);
        admin.setRole(Role.CUSTOMER);
        users.saveAndFlush(admin);
        dispatcher.dispatchPending();
        verify(mail, times(1)).send(any(SimpleMailMessage.class));
        verify(dispatcherOutbox).cancelClaimedPurchaseOrderAlert(entry);
    }

    @Test
    void concurrentScansDoNotDuplicateAlerts() throws Exception {
        var order = create();
        reminder(order.id(), null, today);
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> { start.await(); return alerts.scan(today); });
            var second = executor.submit(() -> { start.await(); return alerts.scan(today); });
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
            assertThat(outbox.findByEventKey(key(order.id(), 1, admin))).isPresent();
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void reschedulingDuringScanLeavesNoPendingOldRevision() throws Exception {
        var order = create();
        reminder(order.id(), null, today);
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var scan = executor.submit(() -> { start.await(); return alerts.scan(today); });
            var update = executor.submit(() -> {
                start.await();
                reminder(order.id(), today, today.plusDays(1));
                return true;
            });
            start.countDown();
            scan.get(30, TimeUnit.SECONDS);
            assertThat(update.get(30, TimeUnit.SECONDS)).isTrue();
            assertThat(outbox.findByEventKey(key(order.id(), 1, admin)))
                .satisfies(entry -> entry.ifPresent(value ->
                    assertThat(value.getStatus()).isEqualTo(NotificationOutboxStatus.CANCELLED)));
            assertThat(outbox.findByEventKey(key(order.id(), 2, admin))).isEmpty();
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private EmailNotificationDispatcher dispatcher(NotificationOutboxService dispatcherOutbox, JavaMailSender mail) {
        return new EmailNotificationDispatcher(dispatcherOutbox, mock(AbandonedCartReminderService.class),
            mock(GiftRegistryEventReminderService.class), overdueAlerts, alerts, mail, "no-reply@example.com");
    }

    private PurchaseOrderDTO create() {
        Product product = new Product();
        product.setSku("FOLLOW-UP-" + UUID.randomUUID());
        product.setName("Purchase SKU");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(1);
        long productId = products.saveAndFlush(product).getId();
        return purchases.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(productId, BigDecimal.valueOf(2))), null));
    }

    private void reminder(long orderId, LocalDate expected, LocalDate date) {
        purchases.updateFollowUpReminder(orderId, new PurchaseOrderDTO.FollowUpReminderUpdate(date != null, expected, date));
    }

    private void receive(PurchaseOrderDTO order, int expected, int amount) {
        purchases.receive(order.id(), new PurchaseOrderDTO.ReceiveRequest(order.lines().getFirst().id(),
            UUID.randomUUID().toString(), BigDecimal.valueOf(expected), BigDecimal.valueOf(amount)));
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("follow-up-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String key(long orderId, long generation, User recipient) {
        return "purchase-follow-up:" + orderId + ":" + generation + ":" + recipient.getId();
    }
}
