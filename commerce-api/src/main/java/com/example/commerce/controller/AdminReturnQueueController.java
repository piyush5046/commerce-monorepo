package com.example.commerce.controller;

import com.example.commerce.dto.AdminReturnQueuePageDTO;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.service.AdminReturnQueueService;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/returns")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminReturnQueueController {
    private final AdminReturnQueueService queue;

    public AdminReturnQueueController(AdminReturnQueueService queue) {
        this.queue = queue;
    }

    @GetMapping
    public AdminReturnQueuePageDTO list(
        @RequestParam(defaultValue = "") String status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        Authentication authentication
    ) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid return queue page.");
        }
        ReturnStatus filter = parseStatus(status);
        return queue.list(
            filter,
            PageRequest.of(page, size, Sort.by(Sort.Order.asc("requestedAt"), Sort.Order.asc("id"))),
            authentication
        );
    }

    private ReturnStatus parseStatus(String value) {
        if (value.isBlank()) return null;
        try {
            return ReturnStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid return status.");
        }
    }
}
