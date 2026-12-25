package com.example.commerce.service;

import com.example.commerce.dto.SupplierDTO;
import com.example.commerce.entity.Supplier;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.SupplierRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class SupplierService {
    private final SupplierRepository suppliers;

    public SupplierService(SupplierRepository suppliers) {
        this.suppliers = suppliers;
    }

    public Page<SupplierDTO> list(String query, boolean activeOnly, Pageable pageable) {
        Page<Supplier> result = activeOnly
            ? suppliers.findByActiveTrueAndNameContainingIgnoreCase(query.trim(), pageable)
            : suppliers.findByNameContainingIgnoreCase(query.trim(), pageable);
        return result.map(SupplierDTO::new);
    }

    public SupplierDTO get(Long id) {
        return new SupplierDTO(suppliers.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Supplier not found")));
    }

    @Transactional
    public SupplierDTO create(SupplierDTO.Create request) {
        return new SupplierDTO(suppliers.saveAndFlush(new Supplier(request.name().strip(), optional(request.contactName()),
            optional(request.email()), optional(request.phone()))));
    }

    @Transactional
    public SupplierDTO update(Long id, SupplierDTO.Update request) {
        Supplier supplier = lock(id, request.expectedRevision());
        supplier.update(request.name().strip(), optional(request.contactName()), optional(request.email()), optional(request.phone()));
        return new SupplierDTO(supplier);
    }

    @Transactional
    public SupplierDTO updateStatus(Long id, SupplierDTO.StatusUpdate request) {
        Supplier supplier = lock(id, request.expectedRevision());
        supplier.setActive(request.active());
        return new SupplierDTO(supplier);
    }

    private Supplier lock(Long id, Long expectedRevision) {
        Supplier supplier = suppliers.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));
        if (supplier.getRevision() != expectedRevision) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Supplier changed. Refresh and try again.");
        }
        return supplier;
    }

    private String optional(String value) {
        if (value == null || value.isBlank()) return null;
        return value.strip();
    }
}
