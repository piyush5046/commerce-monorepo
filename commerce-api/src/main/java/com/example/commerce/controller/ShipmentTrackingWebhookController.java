package com.example.commerce.controller;

import com.example.commerce.service.ShipmentTrackingWebhookService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shipment-tracking")
public class ShipmentTrackingWebhookController {
    private final ShipmentTrackingWebhookService webhookService;

    public ShipmentTrackingWebhookController(ShipmentTrackingWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> receive(
        @RequestBody String payload,
        @RequestHeader("X-Tracking-Signature") String signature
    ) {
        webhookService.receive(payload, signature);
        return ResponseEntity.ok().build();
    }
}
