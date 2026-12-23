package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class ShippingAddressSnapshot {

    @Column(name = "shipping_label", length = 50)
    private String label;

    @Column(name = "shipping_recipient_name", length = 120)
    private String recipientName;

    @Column(name = "shipping_phone", length = 40)
    private String phone;

    @Column(name = "shipping_address_line1", length = 255)
    private String addressLine1;

    @Column(name = "shipping_address_line2", length = 255)
    private String addressLine2;

    @Column(name = "shipping_city", length = 120)
    private String city;

    @Column(name = "shipping_region", length = 120)
    private String region;

    @Column(name = "shipping_postal_code", length = 32)
    private String postalCode;

    @Column(name = "shipping_country", length = 120)
    private String country;

    protected ShippingAddressSnapshot() {}

    public ShippingAddressSnapshot(ShippingAddress address) {
        label = address.getLabel();
        recipientName = address.getRecipientName();
        phone = address.getPhone();
        addressLine1 = address.getAddressLine1();
        addressLine2 = address.getAddressLine2();
        city = address.getCity();
        region = address.getRegion();
        postalCode = address.getPostalCode();
        country = address.getCountry();
    }

    public ShippingAddressSnapshot(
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
        this.label = label;
        this.recipientName = recipientName;
        this.phone = phone;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.city = city;
        this.region = region;
        this.postalCode = postalCode;
        this.country = country;
    }

    public String getLabel() { return label; }
    public String getRecipientName() { return recipientName; }
    public String getPhone() { return phone; }
    public String getAddressLine1() { return addressLine1; }
    public String getAddressLine2() { return addressLine2; }
    public String getCity() { return city; }
    public String getRegion() { return region; }
    public String getPostalCode() { return postalCode; }
    public String getCountry() { return country; }
}
