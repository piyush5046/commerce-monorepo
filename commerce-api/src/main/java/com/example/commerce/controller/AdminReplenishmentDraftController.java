package com.example.commerce.controller;

import com.example.commerce.dto.PurchaseOrderDTO;
import com.example.commerce.dto.ReplenishmentDraftDTO;
import com.example.commerce.service.ReplenishmentDraftService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/admin/inventory/replenishment-drafts")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminReplenishmentDraftController {
    private final ReplenishmentDraftService drafts;

    public AdminReplenishmentDraftController(ReplenishmentDraftService drafts) { this.drafts = drafts; }

    @GetMapping
    public ResultPage list(Authentication authentication, @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page");
        }
        return new ResultPage(drafts.list(authentication.getName(), PageRequest.of(page, size, Sort.by("id").descending())));
    }

    @GetMapping("/{id}")
    public ReplenishmentDraftDTO get(Authentication authentication, @PathVariable Long id) {
        return drafts.get(authentication.getName(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReplenishmentDraftDTO create(Authentication authentication, @Valid @RequestBody ReplenishmentDraftDTO.Create request) {
        return drafts.create(authentication.getName(), request);
    }

    @PutMapping("/{id}")
    public ReplenishmentDraftDTO update(Authentication authentication, @PathVariable Long id,
                                        @Valid @RequestBody ReplenishmentDraftDTO.Update request) {
        return drafts.update(authentication.getName(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication, @PathVariable Long id, @RequestParam long expectedRevision) {
        if (expectedRevision < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid revision");
        drafts.delete(authentication.getName(), id, expectedRevision);
    }

    @PostMapping("/{id}/convert")
    public PurchaseOrderDTO convert(Authentication authentication, @PathVariable Long id,
                                    @Valid @RequestBody ReplenishmentDraftDTO.Convert request) {
        return drafts.convert(authentication.getName(), id, request.expectedRevision());
    }

    public record ResultPage(List<ReplenishmentDraftDTO.Summary> items, int page, int size, long totalElements, int totalPages) {
        public ResultPage(Page<ReplenishmentDraftDTO.Summary> result) {
            this(result.getContent(), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
        }
    }
}
