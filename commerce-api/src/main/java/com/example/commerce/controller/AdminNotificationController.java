package com.example.commerce.controller;

import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.service.AdminNotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/admin/notifications")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminNotificationController {
    private final AdminNotificationService notifications;

    public AdminNotificationController(AdminNotificationService notifications) {
        this.notifications = notifications;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Void> invalidParameter() {
        return ResponseEntity.badRequest().build();
    }

    @GetMapping
    public NotificationPage list(@RequestParam(defaultValue = "") String status,
        @RequestParam(defaultValue = "") String from, @RequestParam(defaultValue = "") String to,
        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        LocalDate startDate = parseDate(from);
        LocalDate endDate = parseDate(to);
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE
            || (startDate != null && endDate != null && startDate.isAfter(endDate))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid notification filter or page");
        }
        NotificationOutboxStatus parsedStatus;
        try {
            parsedStatus = status.isEmpty() ? null : NotificationOutboxStatus.valueOf(status);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid notification status");
        }
        Instant start = startDate == null ? null : startDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant before = endDate == null ? null : endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Page<Notification> result = notifications.list(parsedStatus, start, before,
            PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))))
            .map(Notification::new);
        return new NotificationPage(result.getContent(), result.getNumber(), result.getSize(),
            result.getTotalElements(), result.getTotalPages());
    }

    private LocalDate parseDate(String value) {
        if (value.isEmpty()) return null;
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dates must use YYYY-MM-DD");
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() < 1 || date.getYear() > 9998) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid notification date");
            }
            return date;
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid notification date");
        }
    }

    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retry(@PathVariable long id, @Valid @RequestBody RetryRequest request) {
        if (id <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid notification ID");
        int generation;
        try {
            generation = request.retryGeneration().intValueExact();
        } catch (ArithmeticException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Retry generation must be a whole number");
        }
        notifications.retry(id, generation);
    }

    public record RetryRequest(@NotNull @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal retryGeneration,
        @NotNull @AssertTrue Boolean confirmed) {}

    public record Notification(long id, String recipientEmail, String subject, NotificationOutboxStatus status,
        int attempts, int retryGeneration, Instant createdAt, Instant nextAttemptAt, Instant sentAt, String lastError) {
        public Notification(NotificationOutboxEntry entry) {
            this(entry.getId(), entry.getRecipientEmail(), entry.getSubject(), entry.getStatus(),
                entry.getAttempts(), entry.getRetryGeneration(), entry.getCreatedAt(),
                entry.getStatus() == NotificationOutboxStatus.PENDING ? entry.getNextAttemptAt() : null,
                entry.getSentAt(), entry.getLastError());
        }
    }

    public record NotificationPage(List<Notification> items, int page, int size, long totalElements, int totalPages) {}
}
