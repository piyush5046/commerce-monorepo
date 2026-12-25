package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "suppliers")
public class Supplier {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 200)
    private String name;
    @Column(name = "contact_name", length = 200)
    private String contactName;
    @Column(length = 254)
    private String email;
    @Column(length = 50)
    private String phone;
    @Column(nullable = false)
    private boolean active = true;
    @Column(nullable = false)
    private long revision;

    protected Supplier() {}

    public Supplier(String name, String contactName, String email, String phone) {
        this.name = name;
        this.contactName = contactName;
        this.email = email;
        this.phone = phone;
    }

    public void update(String name, String contactName, String email, String phone) {
        this.name = name;
        this.contactName = contactName;
        this.email = email;
        this.phone = phone;
        revision = Math.addExact(revision, 1);
    }

    public void setActive(boolean active) {
        if (this.active != active) {
            this.active = active;
            revision = Math.addExact(revision, 1);
        }
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getContactName() { return contactName; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public boolean isActive() { return active; }
    public long getRevision() { return revision; }
}
