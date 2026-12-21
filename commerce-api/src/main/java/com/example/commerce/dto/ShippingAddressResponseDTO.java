package com.example.commerce.dto;

import com.example.commerce.entity.ShippingAddress;

public record ShippingAddressResponseDTO(
    Long id,
    String label,
    String recipientName,
    String phone,
    String addressLine1,
    String addressLine2,
    String city,
    String region,
    String postalCode,
    String country,
    boolean defaultAddress
) {
    public ShippingAddressResponseDTO(ShippingAddress address) {
        this(
            address.getId(),
            address.getLabel(),
            address.getRecipientName(),
            address.getPhone(),
            address.getAddressLine1(),
            address.getAddressLine2(),
            address.getCity(),
            address.getRegion(),
            address.getPostalCode(),
            address.getCountry(),
            address.isDefaultAddress()
        );
    }
}
