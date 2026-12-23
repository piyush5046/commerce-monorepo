package com.example.commerce.service;

import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class CarrierTrackingLinkService {
    public String url(String carrier, String trackingNumber) {
        if (carrier == null || trackingNumber == null || trackingNumber.isBlank()) return null;

        String normalized = carrier.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        String baseUrl;
        String parameter;
        switch (normalized) {
            case "ups", "unitedparcelservice" -> {
                baseUrl = "https://www.ups.com/track";
                parameter = "tracknum";
            }
            case "fedex", "federalexpress" -> {
                baseUrl = "https://www.fedex.com/fedextrack/";
                parameter = "trknbr";
            }
            case "usps", "unitedstatespostalservice" -> {
                baseUrl = "https://tools.usps.com/go/TrackConfirmAction";
                parameter = "tLabels";
            }
            case "dhl", "dhlexpress" -> {
                baseUrl = "https://www.dhl.com/global-en/home/tracking.html";
                parameter = "tracking-id";
            }
            default -> {
                return null;
            }
        }
        return UriComponentsBuilder.fromUriString(baseUrl)
            .queryParam(parameter, trackingNumber.trim())
            .build()
            .encode()
            .toUriString();
    }
}
