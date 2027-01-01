package com.example.commerce.controller;

import com.example.commerce.dto.PurchaseOrderDTO;
import com.example.commerce.dto.PurchaseOrderInvoiceDTO;
import com.example.commerce.service.PurchaseOrderInvoiceService;
import com.example.commerce.service.PurchaseOrderService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/admin/purchase-orders")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminPurchaseOrderController {
    private final PurchaseOrderService purchaseOrders;
    private final PurchaseOrderInvoiceService invoices;

    public AdminPurchaseOrderController(PurchaseOrderService purchaseOrders, PurchaseOrderInvoiceService invoices) {
        this.purchaseOrders = purchaseOrders;
        this.invoices = invoices;
    }

    @GetMapping("/invoice-discrepancies")
    public ResponseEntity<ResultPage<PurchaseOrderInvoiceDTO.DiscrepancyLine>> invoiceDiscrepancies(
        @RequestParam(defaultValue = "all") String type,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        if (!java.util.Set.of("all", "quantity", "price", "unknown", "currency").contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid invoice discrepancy type");
        }
        Pageable validated = pageable(page, size);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(new ResultPage<>(invoices.discrepancies(type,
                PageRequest.of(validated.getPageNumber(), validated.getPageSize()))));
    }

    @GetMapping
    public ResultPage<PurchaseOrderDTO.Summary> list(@RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size,
                                                     @RequestParam(defaultValue = "all") String status) {
        Pageable pagination = pageable(page, size);
        return switch (status) {
            case "all" -> new ResultPage<>(purchaseOrders.list(pagination));
            case "overdue" -> new ResultPage<>(purchaseOrders.overdue(pagination));
            case "follow-up-due" -> new ResultPage<>(purchaseOrders.followUpDue(pagination));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid purchase order status filter");
        };
    }

    @GetMapping("/{id}")
    public PurchaseOrderDTO get(@PathVariable Long id) {
        return purchaseOrders.get(id);
    }

    @GetMapping("/incoming")
    public ResultPage<PurchaseOrderDTO.Incoming> incoming(@RequestParam Long productId,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        if (productId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid product ID");
        return new ResultPage<>(purchaseOrders.incoming(productId, pageable(page, size)));
    }

    @GetMapping("/cost-suggestion")
    public ResponseEntity<PurchaseOrderDTO.CostSuggestionResponse> costSuggestion(@RequestParam Long supplierId,
                                                                                 @RequestParam Long productId) {
        if (supplierId <= 0 || productId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid supplier or product ID");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(purchaseOrders.costSuggestion(supplierId, productId));
    }

    @GetMapping("/cost-history")
    public ResponseEntity<ResultPage<PurchaseOrderDTO.CostSuggestion>> costHistory(
        @RequestParam Long supplierId,
        @RequestParam Long productId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        if (supplierId <= 0 || productId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid supplier or product ID");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(new ResultPage<>(purchaseOrders.costHistory(supplierId, productId, pageable(page, size))));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseOrderDTO create(@Valid @RequestBody PurchaseOrderDTO.CreateRequest request) {
        return purchaseOrders.create(request);
    }

    @PutMapping("/{id}/expected-arrival")
    public PurchaseOrderDTO updateArrival(@PathVariable Long id,
                                         @Valid @RequestBody PurchaseOrderDTO.ArrivalUpdate request) {
        return purchaseOrders.updateArrival(id, request);
    }

    @PutMapping("/{id}/follow-up-reminder")
    public PurchaseOrderDTO updateFollowUpReminder(@PathVariable Long id,
            @Valid @RequestBody PurchaseOrderDTO.FollowUpReminderUpdate request) {
        return purchaseOrders.updateFollowUpReminder(id, request);
    }

    @PostMapping("/{id}/cancel")
    public PurchaseOrderDTO cancel(@PathVariable Long id) {
        return purchaseOrders.cancel(id);
    }

    @GetMapping("/{id}/receipts")
    public ResultPage<PurchaseOrderDTO.Receipt> receipts(@PathVariable Long id,
                                                         @RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "20") int size) {
        return new ResultPage<>(purchaseOrders.receipts(id, pageable(page, size)));
    }

    @PostMapping("/{id}/receipts")
    public PurchaseOrderDTO.Receipt receive(@PathVariable Long id,
                                            @Valid @RequestBody PurchaseOrderDTO.ReceiveRequest request) {
        return purchaseOrders.receive(id, request);
    }

    @PostMapping("/{id}/receipts/{receiptId}/reverse")
    public PurchaseOrderDTO.Receipt reverseReceipt(@PathVariable Long id, @PathVariable Long receiptId,
                                                  @Valid @RequestBody PurchaseOrderDTO.ReverseReceiptRequest request) {
        return purchaseOrders.reverseReceipt(id, receiptId, request);
    }

    @GetMapping("/{id}/follow-ups")
    public ResultPage<PurchaseOrderDTO.FollowUp> followUps(@PathVariable Long id,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        return new ResultPage<>(purchaseOrders.followUps(id, pageable(page, size)));
    }

    @PostMapping("/{id}/follow-ups")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseOrderDTO.FollowUp addFollowUp(@PathVariable Long id,
                                                 @Valid @RequestBody PurchaseOrderDTO.FollowUpRequest request) {
        return purchaseOrders.addFollowUp(id, request);
    }

    private Pageable pageable(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page");
        }
        return PageRequest.of(page, size, Sort.by("id").descending());
    }

    public record ResultPage<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
        public ResultPage(Page<T> result) {
            this(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
        }
    }
}
