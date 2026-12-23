package com.example.commerce.controller;

import com.example.commerce.dto.CompleteGuestOrderClaimRequestDTO;
import com.example.commerce.service.GuestOrderClaimService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/guest-order-claims")
@CrossOrigin(origins = "http://localhost:4200")
public class GuestOrderClaimController {
    private final GuestOrderClaimService service;

    public GuestOrderClaimController(GuestOrderClaimService service) {
        this.service = service;
    }

    @PostMapping("/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@Valid @RequestBody CompleteGuestOrderClaimRequestDTO request) {
        service.completeClaim(request);
    }
}
