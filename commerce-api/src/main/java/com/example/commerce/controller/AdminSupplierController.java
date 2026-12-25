package com.example.commerce.controller;

import com.example.commerce.dto.SupplierDTO;
import com.example.commerce.service.SupplierService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/suppliers")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminSupplierController {
    private final SupplierService suppliers;

    public AdminSupplierController(SupplierService suppliers) {
        this.suppliers = suppliers;
    }

    @GetMapping
    public SupplierPage list(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "active") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (q.length() > 100 || (!status.equals("active") && !status.equals("all"))
                || page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid supplier filter or page");
        }
        return new SupplierPage(suppliers.list(q, status.equals("active"),
            PageRequest.of(page, size, Sort.by("name").and(Sort.by("id")))));
    }

    @GetMapping("/{id}")
    public SupplierDTO get(@PathVariable Long id) { return suppliers.get(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierDTO create(@Valid @RequestBody SupplierDTO.Create request) { return suppliers.create(request); }

    @PutMapping("/{id}")
    public SupplierDTO update(@PathVariable Long id, @Valid @RequestBody SupplierDTO.Update request) {
        return suppliers.update(id, request);
    }

    @PutMapping("/{id}/status")
    public SupplierDTO updateStatus(@PathVariable Long id, @Valid @RequestBody SupplierDTO.StatusUpdate request) {
        return suppliers.updateStatus(id, request);
    }

    public record SupplierPage(List<SupplierDTO> items, int page, int size, long totalElements, int totalPages) {
        public SupplierPage(Page<SupplierDTO> result) {
            this(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
        }
    }
}
