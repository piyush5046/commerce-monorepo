package com.example.commerce.repository;

import com.example.commerce.entity.Product;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {
    @Override
    @EntityGraph(attributePaths = "category")
    List<Product> findAll();

    @Override
    @EntityGraph(attributePaths = "category")
    Page<Product> findAll(Specification<Product> specification, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "category")
    Optional<Product> findById(Long id);

    boolean existsBySku(String sku);
    boolean existsBySkuAndIdNot(String sku, Long id);
    boolean existsByParentProductIdAndVariantKeyAndIdNot(Long parentId, String key, Long id);
    boolean existsByParentProductIdAndVariantKey(Long parentId, String key);
    List<Product> findByParentProductIdOrderById(Long parentId);

    String INCOMING_QUANTITY = """
        (select coalesce(sum(cast(line.orderedQuantity as big_decimal) - line.receivedQuantity), 0)
         from PurchaseOrderLine line
         where line.productId = p.id and line.purchaseOrder.status in
             (com.example.commerce.entity.PurchaseOrderStatus.OPEN,
              com.example.commerce.entity.PurchaseOrderStatus.PARTIALLY_RECEIVED))
        """;
    String INVENTORY_FILTER = """
        where (:status = 'all'
            or (:status = 'out_of_stock' and p.stockQuantity = 0)
            or (:status = 'low_stock' and p.stockQuantity > 0 and p.stockQuantity <= :threshold)
            or (:status = 'in_stock' and p.stockQuantity > 0))
          and (lower(p.sku) like :pattern escape '!'
            or lower(coalesce(parent.name, p.name)) like :pattern escape '!')
        """;
    String REPLENISHMENT_FILTER = """
        where p.reorderPoint is not null and p.stockQuantity <= p.reorderPoint
          and (lower(p.sku) like :pattern escape '!'
            or lower(coalesce(parent.name, p.name)) like :pattern escape '!')
        """;

    @EntityGraph(attributePaths = {"parentProduct", "preferredSupplier"})
    @Query(value = "select p, " + INCOMING_QUANTITY + " from Product p left join p.parentProduct parent "
        + INVENTORY_FILTER, countQuery = "select count(p) from Product p left join p.parentProduct parent "
        + INVENTORY_FILTER)
    Page<Object[]> findInventory(@Param("status") String status, @Param("threshold") int threshold,
                                 @Param("pattern") String pattern, Pageable pageable);

    @EntityGraph(attributePaths = {"parentProduct", "preferredSupplier"})
    @Query(value = "select p, " + INCOMING_QUANTITY + " from Product p left join p.parentProduct parent "
        + REPLENISHMENT_FILTER + "order by (p.reorderPoint - p.stockQuantity) desc, p.stockQuantity asc, p.id asc",
        countQuery = "select count(p) from Product p left join p.parentProduct parent " + REPLENISHMENT_FILTER)
    Page<Object[]> findReplenishment(@Param("pattern") String pattern, Pageable pageable);

    @EntityGraph(attributePaths = {"parentProduct", "preferredSupplier"})
    @Query("select p, " + INCOMING_QUANTITY + " from Product p where p.id in :ids")
    List<Object[]> findInventoryByIds(@Param("ids") List<Long> ids);

    @Query("select coalesce(p.parentProduct.id, p.id) from Product p where p.id = :id")
    Optional<Long> findRootId(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select p from Product p where p.parentProduct.id = :parentId and p.stockQuantity > 0")
    List<Product> findAvailableVariantsForUpdate(@Param("parentId") Long parentId);

    @EntityGraph(attributePaths = "category")
    List<Product> findByParentProductIsNull();

    @EntityGraph(attributePaths = "category")
    List<Product> findByIdIn(List<Long> ids);

    @Query("""
        select p.parentProduct.id, count(p), sum(p.stockQuantity)
        from Product p where p.parentProduct.id in :ids group by p.parentProduct.id
        """)
    List<Object[]> summarizeVariants(@Param("ids") List<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select product from Product product where product.id = :productId")
    Optional<Product> findByIdForUpdate(@Param("productId") Long productId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE Product p
        SET p.stockQuantity = p.stockQuantity - :quantity
        WHERE p.id = :productId AND p.stockQuantity >= :quantity
        """)
    int decrementStockIfAvailable(@Param("productId") Long productId, @Param("quantity") int quantity);

}