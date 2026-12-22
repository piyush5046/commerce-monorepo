package com.example.commerce.service;

import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.repository.NotificationOutboxRepository;
import java.time.Instant;
import java.util.ArrayList;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminNotificationService {
    private final NotificationOutboxRepository repository;

    public AdminNotificationService(NotificationOutboxRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public Page<NotificationOutboxEntry> list(NotificationOutboxStatus status, Instant from, Instant before,
        Pageable pageable) {
        return repository.findAll((root, query, cb) -> {
            var conditions = new ArrayList<Predicate>();
            if (status != null) conditions.add(cb.equal(root.get("status"), status));
            if (from != null) conditions.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (before != null) conditions.add(cb.lessThan(root.get("createdAt"), before));
            return cb.and(conditions.toArray(Predicate[]::new));
        }, pageable);
    }

    @Transactional
    public void retry(long id, int generation) {
        if (repository.retryFailed(id, NotificationOutboxStatus.FAILED, NotificationOutboxStatus.PENDING,
            generation, Instant.now()) == 1) return;
        if (!repository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found");
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Notification changed or is not failed; refresh");
    }
}
