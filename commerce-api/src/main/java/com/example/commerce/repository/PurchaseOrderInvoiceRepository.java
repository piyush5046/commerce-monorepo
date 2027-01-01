package com.example.commerce.repository;

import com.example.commerce.entity.PurchaseOrderInvoice;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderInvoiceRepository extends JpaRepository<PurchaseOrderInvoice, Long> {
    Page<PurchaseOrderInvoice> findByPurchaseOrderId(Long orderId, Pageable pageable);
    Optional<PurchaseOrderInvoice> findByPurchaseOrderIdAndRequestKey(Long orderId, String requestKey);
    Optional<PurchaseOrderInvoice> findByPurchaseOrderIdAndActiveNumberKey(Long orderId, String activeNumberKey);
    Optional<PurchaseOrderInvoice> findByPurchaseOrderIdAndId(Long orderId, Long id);

    @Query(value = """
        select l.purchase_order_line_id, sum(cast(l.quantity as decimal(38, 0)))
        from purchase_order_invoice_lines l
        join purchase_order_invoices i on i.id = l.invoice_id
        where i.purchase_order_id = :orderId and i.voided_at is null
        group by l.purchase_order_line_id
        """, nativeQuery = true)
    List<Object[]> activeQuantities(@Param("orderId") Long orderId);

    String DISCREPANCY_FROM = """
        from purchase_order_lines pol
        join purchase_orders po on po.id = pol.purchase_order_id
        join (
            select pil.purchase_order_line_id as line_id,
                   sum(cast(pil.quantity as decimal(38, 0))) as invoiced_quantity,
                   min(case when line.unit_cost is not null and ord.cost_currency is not null
                                 and inv.currency = ord.cost_currency then pil.unit_cost else null end) as min_cost,
                   max(case when line.unit_cost is not null and ord.cost_currency is not null
                                 and inv.currency = ord.cost_currency then pil.unit_cost else null end) as max_cost,
                   max(case when line.unit_cost is null or ord.cost_currency is null then 1 else 0 end) as unknown_cost,
                   max(case when line.unit_cost is not null and ord.cost_currency is not null
                                 and inv.currency <> ord.cost_currency then 1 else 0 end) as currency_mismatch
            from purchase_order_invoice_lines pil
            join purchase_order_invoices inv on inv.id = pil.invoice_id
            join purchase_order_lines line on line.id = pil.purchase_order_line_id
            join purchase_orders ord on ord.id = line.purchase_order_id
            where inv.voided_at is null
            group by pil.purchase_order_line_id
        ) totals on totals.line_id = pol.id
        """;
    String DISCREPANCY_FILTER = """
        where
          (:type in ('all', 'quantity') and
              (totals.invoiced_quantity > pol.received_quantity or totals.invoiced_quantity > pol.ordered_quantity))
          or (:type in ('all', 'price') and
              (totals.min_cost < pol.unit_cost or totals.max_cost > pol.unit_cost))
          or (:type in ('all', 'unknown') and totals.unknown_cost = 1)
          or (:type in ('all', 'currency') and totals.currency_mismatch = 1)
        """;

    @Query(value = """
        select po.id, po.supplier, po.status, pol.id, pol.sku, pol.product_name, pol.variant_size,
               pol.variant_color, pol.ordered_quantity, pol.received_quantity, totals.invoiced_quantity,
               po.cost_currency, pol.unit_cost, totals.min_cost, totals.max_cost,
               totals.unknown_cost, totals.currency_mismatch
        """ + DISCREPANCY_FROM + DISCREPANCY_FILTER + " order by po.id desc, pol.id asc",
        countQuery = "select count(*) " + DISCREPANCY_FROM + DISCREPANCY_FILTER,
        nativeQuery = true)
    Page<Object[]> discrepancyLines(@Param("type") String type, Pageable pageable);
}
