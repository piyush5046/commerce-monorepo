package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "gift_registry_settings")
public class GiftRegistrySettings {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id = SINGLETON_ID;

    @Column(name = "reservation_hold_hours", nullable = false)
    private int reservationHoldHours = 24;

    public Long getId() { return id; }
    public int getReservationHoldHours() { return reservationHoldHours; }
    public void setReservationHoldHours(int reservationHoldHours) {
        this.reservationHoldHours = reservationHoldHours;
    }
}
