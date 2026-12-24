package com.example.commerce.service;

import com.example.commerce.dto.ProductPriceHistoryPointDTO;
import com.example.commerce.dto.ProductPriceHistoryResponseDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.ProductPriceHistory;
import com.example.commerce.repository.ProductPriceHistoryRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ProductPriceHistoryService {

    private final ProductPriceHistoryRepository repository;

    public ProductPriceHistoryService(ProductPriceHistoryRepository repository) {
        this.repository = repository;
    }

    public void recordInitialPrice(Product product) {
        record(product, product.getPrice());
    }

    public void recordPriceChange(Product product, BigDecimal previousPrice, BigDecimal currentPrice) {
        if (previousPrice.compareTo(currentPrice) != 0) record(product, currentPrice);
    }

    @Transactional(readOnly = true)
    public ProductPriceHistoryResponseDTO getPriceHistory(Product product) {
        var records = repository.findTop100ByProduct_IdOrderByRecordedAtDescIdDesc(product.getId());
        long totalRecords = repository.countByProduct_Id(product.getId());
        var points = records.stream()
            .sorted(Comparator.comparing(ProductPriceHistory::getRecordedAt).thenComparing(ProductPriceHistory::getId))
            .map(record -> new ProductPriceHistoryPointDTO(
                record.getId(),
                record.getPrice(),
                record.getRecordedAt()
            ))
            .toList();
        return new ProductPriceHistoryResponseDTO(
            product.getId(),
            product.getSku(),
            product.getPrice(),
            repository.findLowestPriceByProductId(product.getId()).orElse(null),
            repository.findFirstByProduct_IdOrderByRecordedAtAscIdAsc(product.getId())
                .map(ProductPriceHistory::getRecordedAt)
                .orElse(null),
            totalRecords,
            totalRecords > points.size(),
            points
        );
    }

    private void record(Product product, BigDecimal price) {
        ProductPriceHistory history = new ProductPriceHistory();
        history.setProduct(product);
        history.setPrice(price);
        history.setRecordedAt(Instant.now());
        repository.save(history);
    }
}
