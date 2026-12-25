package com.example.commerce.service;

import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.PurchaseOrder;
import com.example.commerce.entity.Role;
import com.example.commerce.repository.PurchaseOrderRepository;
import com.example.commerce.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PurchaseOrderOverdueAlertService {
    private static final String PREFIX = "purchase-overdue:";
    private static final int BATCH_SIZE = 100;
    private final PurchaseOrderRepository orders;
    private final UserRepository users;
    private final NotificationOutboxService notifications;
    private final TransactionTemplate transactions;
    private final String frontendBaseUrl;

    public PurchaseOrderOverdueAlertService(PurchaseOrderRepository orders, UserRepository users,
            NotificationOutboxService notifications, PlatformTransactionManager transactionManager,
            @Value("${app.frontend.base-url:http://localhost:4200}") String frontendBaseUrl) {
        this.orders = orders;
        this.users = users;
        this.notifications = notifications;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.frontendBaseUrl = frontendBaseUrl;
    }

    public int scan(LocalDate today) {
        long afterId = 0;
        int queued = 0;
        List<Long> ids;
        do {
            ids = orders.findOverdueIdsAfter(afterId, today, PageRequest.of(0, BATCH_SIZE));
            for (Long id : ids) {
                queued += Objects.requireNonNull(transactions.execute(status -> queueOrder(id, today)));
                afterId = id;
            }
        } while (ids.size() == BATCH_SIZE);
        return queued;
    }

    private int queueOrder(Long id, LocalDate today) {
        PurchaseOrder order = orders.findByIdForUpdate(id).orElse(null);
        if (order == null || !order.isOverdue(today)) return 0;
        int queued = 0;
        for (var admin : users.findAllByRole(Role.ADMIN)) {
            if (notifications.enqueuePurchaseOrderOverdueAlert(order, admin, frontendBaseUrl)) queued++;
        }
        return queued;
    }

    @Transactional(readOnly = true)
    public boolean isCurrentAlert(NotificationOutboxEntry entry, LocalDate today) {
        AlertKey key = parseKey(entry.getEventKey());
        if (key == null) return false;
        PurchaseOrder order = orders.findById(key.orderId()).orElse(null);
        if (order == null || order.getArrivalDateGeneration() != key.generation() || !order.isOverdue(today)) return false;
        return users.findById(key.adminId())
            .filter(user -> user.getRole() == Role.ADMIN && user.getEmail().equalsIgnoreCase(entry.getRecipientEmail()))
            .isPresent();
    }

    public static boolean isOverdueAlert(String eventKey) {
        return eventKey != null && eventKey.startsWith(PREFIX);
    }

    private AlertKey parseKey(String eventKey) {
        if (!isOverdueAlert(eventKey)) return null;
        String[] parts = eventKey.split(":", -1);
        if (parts.length != 4) return null;
        try {
            long orderId = Long.parseLong(parts[1]);
            long generation = Long.parseLong(parts[2]);
            long adminId = Long.parseLong(parts[3]);
            return orderId > 0 && generation >= 0 && adminId > 0 ? new AlertKey(orderId, generation, adminId) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private record AlertKey(long orderId, long generation, long adminId) {}
}
