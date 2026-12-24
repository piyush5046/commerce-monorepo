package com.example.commerce.repository;

import com.example.commerce.entity.ProductPriceHistory;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductPriceHistoryRepository extends JpaRepository<ProductPriceHistory, Long> {
    List<ProductPriceHistory> findTop100ByProduct_IdOrderByRecordedAtDescIdDesc(Long productId);
    long countByProduct_Id(Long productId);

    @Query("""
        select min(history.price)
        from ProductPriceHistory history
        where history.product.id = :productId
        """)
    Optional<BigDecimal> findLowestPriceByProductId(@Param("productId") Long productId);

    Optional<ProductPriceHistory> findFirstByProduct_IdOrderByRecordedAtAscIdAsc(Long productId);
}
