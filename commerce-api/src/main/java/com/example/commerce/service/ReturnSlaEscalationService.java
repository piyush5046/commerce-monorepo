package com.example.commerce.service;

import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderReturnRepository;
import com.example.commerce.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReturnSlaEscalationService {
    private static final int BATCH_SIZE = 50;
    private static final List<ReturnStatus> SLA_STATUSES = List.of(
        ReturnStatus.REQUESTED,
        ReturnStatus.IN_TRANSIT,
        ReturnStatus.RECEIVED
    );

    private final OrderReturnRepository returns;
    private final UserRepository users;
    private final NotificationOutboxService notifications;
    private final ReturnSlaPolicy slaPolicy;

    public ReturnSlaEscalationService(
        OrderReturnRepository returns,
        UserRepository users,
        NotificationOutboxService notifications,
        ReturnSlaPolicy slaPolicy
    ) {
        this.returns = returns;
        this.users = users;
        this.notifications = notifications;
        this.slaPolicy = slaPolicy;
    }

    @Transactional
    public int scan(Instant now) {
        List<User> admins = users.findAllByRole(Role.ADMIN);
        if (admins.isEmpty()) return 0;

        int notificationsCreated = 0;
        int pageNumber = 0;
        Page<OrderReturn> page;
        do {
            page = returns.findByStatusIn(
                SLA_STATUSES,
                PageRequest.of(
                    pageNumber,
                    BATCH_SIZE,
                    Sort.by(Sort.Order.asc("requestedAt"), Sort.Order.asc("id"))
                )
            );
            for (OrderReturn orderReturn : page.getContent()) {
                Instant dueAt = slaPolicy.dueAt(orderReturn);
                if (dueAt == null || dueAt.isAfter(now)) continue;

                for (User admin : admins) {
                    boolean initialAlertCreated = notifications.enqueueReturnSlaAlert(
                        orderReturn,
                        admin.getId(),
                        admin.getEmail(),
                        dueAt,
                        false
                    );
                    if (initialAlertCreated) notificationsCreated++;
                    if (!initialAlertCreated && slaPolicy.isFollowUpDue(dueAt, now)
                        && notifications.enqueueReturnSlaAlert(
                            orderReturn,
                            admin.getId(),
                            admin.getEmail(),
                            dueAt,
                            true
                        )) {
                        notificationsCreated++;
                    }
                }
            }
            pageNumber++;
        } while (pageNumber < page.getTotalPages());

        return notificationsCreated;
    }
}
