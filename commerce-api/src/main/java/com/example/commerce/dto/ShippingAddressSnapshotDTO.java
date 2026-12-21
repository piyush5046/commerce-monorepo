package com.example.commerce.dto;

import com.example.commerce.entity.ShippingAddressSnapshot;

public record ShippingAddressSnapshotDTO(
    String label,
    String recipientName,
    String phone,
    String addressLine1,
    String addressLine2,
    String city,
    String region,
    String postalCode,
    String country
) {
    public ShippingAddressSnapshotDTO(ShippingAddressSnapshot address) {
        this(
            address.getLabel(),
            address.getRecipientName(),
            address.getPhone(),
            address.getAddressLine1(),
            address.getAddressLine2(),
            address.getCity(),
            address.getRegion(),
            address.getPostalCode(),
            address.getCountry()
        );
    }
}
