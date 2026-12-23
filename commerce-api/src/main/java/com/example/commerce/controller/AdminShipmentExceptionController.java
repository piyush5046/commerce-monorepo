package com.example.commerce.controller;

import com.example.commerce.dto.AdminShipmentExceptionDTO;
import com.example.commerce.dto.AdminShipmentExceptionPageDTO;
import com.example.commerce.dto.ShipmentExceptionResolutionRequestDTO;
import com.example.commerce.service.AdminShipmentExceptionService;
import jakarta.validation.Valid;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/shipment-exceptions")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminShipmentExceptionController {
    private final AdminShipmentExceptionService exceptions;

    public AdminShipmentExceptionController(AdminShipmentExceptionService exceptions) {
        this.exceptions = exceptions;
    }

    @GetMapping
    public AdminShipmentExceptionPageDTO list(
        @RequestParam(defaultValue = "OPEN") String status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid shipment exception page.");
        }
        boolean resolved = switch (status.toUpperCase(Locale.ROOT)) {
            case "OPEN" -> false;
            case "RESOLVED" -> true;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid shipment exception status.");
        };
        return exceptions.list(resolved, PageRequest.of(page, size));
    }

    @PutMapping("/{eventId}/resolve")
    @ResponseStatus(HttpStatus.OK)
    public AdminShipmentExceptionDTO resolve(
        @PathVariable long eventId,
        @Valid @RequestBody ShipmentExceptionResolutionRequestDTO request,
        Authentication authentication
    ) {
        if (eventId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid shipment exception ID.");
        }
        return exceptions.resolve(eventId, request.resolutionNote(), authentication.getName());
    }
}
