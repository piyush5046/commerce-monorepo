package com.example.commerce.controller;

import com.example.commerce.dto.InventoryCycleCountDTO;
import com.example.commerce.service.InventoryCycleCountService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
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
@RequestMapping("/api/admin/inventory/cycle-counts")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminInventoryCycleCountController {
    private final InventoryCycleCountService counts;

    public AdminInventoryCycleCountController(InventoryCycleCountService counts) { this.counts = counts; }

    @GetMapping
    public ResponseEntity<ResultPage> list(@RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(new ResultPage(counts.list(PageRequest.of(page, size, Sort.by("id").descending()))));
    }

    @GetMapping("/{id}")
    public ResponseEntity<InventoryCycleCountDTO> get(@PathVariable Long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(counts.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryCycleCountDTO create(Authentication authentication, @Valid @RequestBody InventoryCycleCountDTO.Create request) {
        return counts.create(authentication.getName(), request);
    }

    @PostMapping("/{id}/lines/{lineId}/start")
    public InventoryCycleCountDTO start(Authentication authentication, @PathVariable Long id, @PathVariable Long lineId,
                                        @Valid @RequestBody InventoryCycleCountDTO.Start request) {
        return counts.start(id, lineId, request.expectedRevision(), authentication.getName());
    }

    @PostMapping("/{id}/lines/{lineId}/count")
    public InventoryCycleCountDTO count(Authentication authentication, @PathVariable Long id, @PathVariable Long lineId,
                                        @Valid @RequestBody InventoryCycleCountDTO.Count request) {
        return counts.count(id, lineId, request.expectedRevision(), request.countedStock(), authentication.getName());
    }

    @PostMapping("/{id}/lines/{lineId}/apply")
    public InventoryCycleCountDTO apply(Authentication authentication, @PathVariable Long id, @PathVariable Long lineId,
                                        @Valid @RequestBody InventoryCycleCountDTO.Apply request) {
        return counts.apply(id, lineId, request.expectedRevision(), request.reason(), authentication.getName());
    }

    @PostMapping("/{id}/close")
    public InventoryCycleCountDTO close(Authentication authentication, @PathVariable Long id,
                                        @Valid @RequestBody InventoryCycleCountDTO.Close request) {
        return counts.close(id, request.confirmed(), authentication.getName());
    }

    public record ResultPage(List<InventoryCycleCountDTO.Summary> items, int page, int size,
                             long totalElements, int totalPages) {
        public ResultPage(Page<InventoryCycleCountDTO.Summary> page) {
            this(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
        }
    }
}
