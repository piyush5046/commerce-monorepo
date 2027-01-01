package com.example.commerce.service;

import com.example.commerce.dto.InventoryCycleCountDTO;
import com.example.commerce.entity.InventoryCycleCount;
import com.example.commerce.entity.InventoryCycleCountLine;
import com.example.commerce.entity.Product;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.InventoryCycleCountRepository;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
public class InventoryCycleCountService {
    private final InventoryCycleCountRepository counts;
    private final InventoryMovementRepository movementRepository;
    private final ProductRepository products;
    private final UserRepository users;
    private final InventoryMovementService movements;
    private final StockAlertService stockAlerts;

    public InventoryCycleCountService(InventoryCycleCountRepository counts, InventoryMovementRepository movementRepository,
                                      ProductRepository products, UserRepository users, InventoryMovementService movements,
                                      StockAlertService stockAlerts) {
        this.counts = counts;
        this.movementRepository = movementRepository;
        this.products = products;
        this.users = users;
        this.movements = movements;
        this.stockAlerts = stockAlerts;
    }

    public Page<InventoryCycleCountDTO.Summary> list(Pageable pageable) {
        return counts.findAll(pageable).map(InventoryCycleCountDTO.Summary::new);
    }

    public InventoryCycleCountDTO get(Long id) {
        return detail(counts.findById(id).orElseThrow(() -> new ResourceNotFoundException("Cycle count not found")));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryCycleCountDTO create(String actor, InventoryCycleCountDTO.Create request) {
        String key = requestKey(request.requestKey());
        if (new HashSet<>(request.productIds()).size() != request.productIds().size()) {
            throw badRequest("Each SKU can appear only once.");
        }
        String recordedActor = users.findByEmailForUpdate(actor)
            .orElseThrow(() -> new ResourceNotFoundException("Administrator not found")).getEmail();
        var existing = counts.findByCreatedByAndRequestKey(recordedActor, key);
        if (existing.isPresent()) {
            var count = existing.get();
            if (!new HashSet<>(request.productIds()).equals(
                new HashSet<>(count.getLines().stream().map(InventoryCycleCountLine::getProductId).toList()))) {
                throw conflict("Request key already used for a different cycle count.");
            }
            return detail(count);
        }
        InventoryCycleCount count = new InventoryCycleCount(recordedActor, key);
        for (Long productId : request.productIds().stream().sorted().toList()) {
            Product product = products.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("SKU not found with id: " + productId));
            count.addLine(new InventoryCycleCountLine(product));
        }
        return detail(counts.saveAndFlush(count));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryCycleCountDTO start(Long id, Long lineId, long revision, String actor) {
        InventoryCycleCount count = lockOpen(id);
        InventoryCycleCountLine line = editableLine(count, lineId, revision);
        Product product = lockProduct(line.getProductId(), false);
        ensureIdentity(line, product);
        line.start(product.getStockQuantity(), movementRepository.latestId(product.getId()), actor);
        counts.flush();
        return detail(count);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryCycleCountDTO count(Long id, Long lineId, long revision, BigDecimal quantity, String actor) {
        int stock = wholeStock(quantity);
        InventoryCycleCount count = lockOpen(id);
        InventoryCycleCountLine line = editableLine(count, lineId, revision);
        if (line.getStartedAt() == null) throw conflict("Start counting this SKU first.");
        Product product = lockProduct(line.getProductId(), false);
        ensureCurrent(line, product);
        line.count(stock, actor);
        counts.flush();
        return detail(count);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryCycleCountDTO apply(Long id, Long lineId, long revision, String reason, String actor) {
        InventoryCycleCount count = lockOpen(id);
        InventoryCycleCountLine line = editableLine(count, lineId, revision);
        if (line.getCountedStock() == null) throw conflict("Record a count before approving it.");
        Product product = lockProduct(line.getProductId(), true);
        ensureCurrent(line, product);
        int before = product.getStockQuantity();
        product.setStockQuantity(line.getCountedStock());
        movements.recordCycleCount(product, before, count.getId(), actor);
        if (before == 0 && product.getStockQuantity() > 0) {
            products.flush();
            stockAlerts.notifyBackInStock(product.getId());
        }
        line.apply(actor, reason.strip());
        counts.flush();
        return detail(count);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryCycleCountDTO close(Long id, boolean confirmed, String actor) {
        if (!confirmed) throw badRequest("Confirm that incomplete lines will be abandoned.");
        InventoryCycleCount count = counts.findForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Cycle count not found"));
        if (count.getClosedAt() == null) count.close(actor);
        counts.flush();
        return detail(count);
    }

    private InventoryCycleCountDTO detail(InventoryCycleCount count) {
        List<InventoryCycleCountDTO.Line> lines = count.getLines().stream().map(line -> {
            Product product = products.findById(line.getProductId()).orElse(null);
            Integer stock = product == null ? null : product.getStockQuantity();
            boolean identityChanged = product != null && !identityMatches(line, product);
            boolean stale = line.getAppliedAt() == null && line.getStartedAt() != null
                && (product == null || identityChanged || !Objects.equals(line.getBaselineStock(), stock)
                    || !Objects.equals(line.getBaselineMovementId(), movementRepository.latestId(line.getProductId())));
            return new InventoryCycleCountDTO.Line(line, stock, stale, identityChanged);
        }).toList();
        return new InventoryCycleCountDTO(count.getId(), count.getCreatedBy(), count.getCreatedAt(),
            count.getClosedBy(), count.getClosedAt(), lines);
    }

    private Product lockProduct(Long productId, boolean lockRoot) {
        if (lockRoot) {
            Long root = products.findRootId(productId)
                .orElseThrow(() -> new ResourceNotFoundException("SKU no longer exists"));
            products.findByIdForUpdate(root).orElseThrow(() -> new ResourceNotFoundException("SKU no longer exists"));
        }
        return products.findByIdForUpdate(productId)
            .orElseThrow(() -> new ResourceNotFoundException("SKU no longer exists"));
    }

    private void ensureCurrent(InventoryCycleCountLine line, Product product) {
        ensureIdentity(line, product);
        if (!Objects.equals(line.getBaselineStock(), product.getStockQuantity())
            || !Objects.equals(line.getBaselineMovementId(), movementRepository.latestId(product.getId()))) {
            throw conflict("Stock changed since counting began. Start a new count for this SKU.");
        }
    }

    private void ensureIdentity(InventoryCycleCountLine line, Product product) {
        if (!identityMatches(line, product)) {
            throw conflict("SKU or option changed. Create a new cycle count for the current SKU.");
        }
    }

    private boolean identityMatches(InventoryCycleCountLine line, Product product) {
        return Objects.equals(line.getSku(), product.getSku())
            && Objects.equals(line.getVariantSize(), product.getVariantSize())
            && Objects.equals(line.getVariantColor(), product.getVariantColor());
    }

    private InventoryCycleCount lockOpen(Long id) {
        InventoryCycleCount count = counts.findForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Cycle count not found"));
        if (count.getClosedAt() != null) throw conflict("Cycle count is closed.");
        return count;
    }

    private InventoryCycleCountLine editableLine(InventoryCycleCount count, Long lineId, long revision) {
        InventoryCycleCountLine line = count.getLines().stream().filter(item -> item.getId().equals(lineId)).findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("Cycle count line not found"));
        if (line.getRevision() != revision) throw conflict("Count changed. Refresh and review it.");
        if (line.getAppliedAt() != null) throw conflict("This count has already been approved.");
        return line;
    }

    private int wholeStock(BigDecimal value) {
        try {
            int stock = value.intValueExact();
            if (stock < 0) throw badRequest("Counted stock must be nonnegative.");
            return stock;
        } catch (ArithmeticException error) {
            throw badRequest("Counted stock must be a whole number.");
        }
    }

    private String requestKey(String value) {
        try {
            UUID key = UUID.fromString(value);
            if (!key.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException("Invalid UUID");
            return key.toString();
        } catch (IllegalArgumentException error) {
            throw badRequest("Request key must be a UUID.");
        }
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
