package com.example.commerce.controller;

import com.example.commerce.dto.PurchaseOrderInvoiceDTO;
import com.example.commerce.service.PurchaseOrderInvoiceService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/purchase-orders/{orderId}")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminPurchaseOrderInvoiceController {
    private final PurchaseOrderInvoiceService invoices;

    public AdminPurchaseOrderInvoiceController(PurchaseOrderInvoiceService invoices) {
        this.invoices = invoices;
    }

    @GetMapping("/invoices")
    public ResponseEntity<AdminPurchaseOrderController.ResultPage<PurchaseOrderInvoiceDTO>> list(
        @PathVariable Long orderId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page.");
        }
        var result = invoices.list(orderId, PageRequest.of(page, size, Sort.by("id").descending()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(new AdminPurchaseOrderController.ResultPage<>(result));
    }

    @GetMapping("/invoice-reconciliation")
    public ResponseEntity<List<PurchaseOrderInvoiceDTO.ReconciliationLine>> reconciliation(@PathVariable Long orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(invoices.reconciliation(orderId));
    }

    @PostMapping("/invoices")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseOrderInvoiceDTO create(@PathVariable Long orderId,
                                           @Valid @RequestBody PurchaseOrderInvoiceDTO.CreateRequest request) {
        return invoices.create(orderId, request);
    }

    @PostMapping("/invoices/{invoiceId}/void")
    public PurchaseOrderInvoiceDTO voidInvoice(@PathVariable Long orderId, @PathVariable Long invoiceId,
                                                @Valid @RequestBody PurchaseOrderInvoiceDTO.VoidRequest request) {
        return invoices.voidInvoice(orderId, invoiceId, request);
    }
}
