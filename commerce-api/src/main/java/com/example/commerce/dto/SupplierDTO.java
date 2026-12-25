package com.example.commerce.dto;

import com.example.commerce.entity.Supplier;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record SupplierDTO(Long id, String name, String contactName, String email, String phone,
                          boolean active, long revision) {
    public SupplierDTO(Supplier supplier) {
        this(supplier.getId(), supplier.getName(), supplier.getContactName(), supplier.getEmail(),
            supplier.getPhone(), supplier.isActive(), supplier.getRevision());
    }

    public record Create(@NotBlank @Size(max = 200) String name,
                         @Size(max = 200) String contactName,
                         @Email @Size(max = 254) String email,
                         @Size(max = 50) String phone) {}

    public record Update(@NotNull @PositiveOrZero Long expectedRevision,
                         @NotBlank @Size(max = 200) String name,
                         @Size(max = 200) String contactName,
                         @Email @Size(max = 254) String email,
                         @Size(max = 50) String phone) {}

    public record StatusUpdate(@NotNull @PositiveOrZero Long expectedRevision, @NotNull Boolean active) {}
}
