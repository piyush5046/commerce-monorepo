package com.example.commerce.repository;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesAnalyticsRepository extends JpaRepository<Order, Long> {
    interface OrderTotals {
        String getCurrency();
        OrderStatus getOrderStatus();
        PaymentStatus getPaymentStatus();
        long getOrderCount();
        BigDecimal getTotalAmount();
    }

    interface ProductTotals {
        String getSku();
        String getName();
        long getUnits();
        BigDecimal getMerchandiseAmount();
    }

    @Query("""
        select o.currency as currency, o.status as orderStatus, p.status as paymentStatus,
               count(o) as orderCount, sum(o.totalAmount) as totalAmount
        from Order o left join Payment p on p.order = o
        where o.createdAt >= :start and o.createdAt < :end
          and (p.id is null or not exists (
              select p2.id from Payment p2 where p2.order = o
              and (p2.createdAt > p.createdAt or (p2.createdAt = p.createdAt and p2.id > p.id))
          ))
        group by o.currency, o.status, p.status
        """)
    List<OrderTotals> orderTotals(@Param("start") Instant start, @Param("end") Instant end);

    @Query("""
        select i.skuSnapshot as sku, i.productNameSnapshot as name,
               sum(i.quantity) as units, sum(i.lineTotal) as merchandiseAmount
        from OrderItem i join Payment p on p.order = i.order
        where i.order.createdAt >= :start and i.order.createdAt < :end
          and ((:currency is null and i.order.currency is null) or i.order.currency = :currency)
          and p.status in :paidStatuses
          and not exists (
              select p2.id from Payment p2 where p2.order = i.order
              and (p2.createdAt > p.createdAt or (p2.createdAt = p.createdAt and p2.id > p.id))
          )
        group by i.skuSnapshot, i.productNameSnapshot
        order by sum(i.quantity) desc, i.skuSnapshot asc, i.productNameSnapshot asc
        """)
    List<ProductTotals> topProducts(@Param("start") Instant start, @Param("end") Instant end,
        @Param("paidStatuses") List<PaymentStatus> paidStatuses, @Param("currency") String currency,
        Pageable pageable);
}
