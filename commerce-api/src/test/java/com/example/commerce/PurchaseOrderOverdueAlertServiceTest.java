package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.commerce.repository.PurchaseOrderRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.NotificationOutboxService;
import com.example.commerce.service.PurchaseOrderOverdueAlertService;
import com.example.commerce.service.PurchaseOrderFollowUpAlertService;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class PurchaseOrderOverdueAlertServiceTest {
    @Test
    void scansBeyondTheFirstHundredCandidates() {
        var orders = mock(PurchaseOrderRepository.class);
        var transactions = mock(PlatformTransactionManager.class);
        var today = LocalDate.of(2026, 12, 25);
        when(transactions.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        when(orders.findOverdueIdsAfter(eq(0L), eq(today), any()))
            .thenReturn(LongStream.rangeClosed(1, 100).boxed().toList());
        when(orders.findOverdueIdsAfter(eq(100L), eq(today), any())).thenReturn(List.of(101L));
        var service = new PurchaseOrderOverdueAlertService(orders, mock(UserRepository.class),
            mock(NotificationOutboxService.class), transactions, "http://localhost:4200");

        assertThat(service.scan(today)).isZero();
        verify(orders).findByIdForUpdate(101L);
    }

    @Test
    void followUpScanContinuesBeyondTheFirstHundredCandidates() {
        var orders = mock(PurchaseOrderRepository.class);
        var transactions = mock(PlatformTransactionManager.class);
        var today = LocalDate.of(2026, 12, 25);
        when(transactions.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        when(orders.findFollowUpDueIdsAfter(eq(0L), eq(today), any()))
            .thenReturn(LongStream.rangeClosed(1, 100).boxed().toList());
        when(orders.findFollowUpDueIdsAfter(eq(100L), eq(today), any())).thenReturn(List.of(101L));
        var service = new PurchaseOrderFollowUpAlertService(orders, mock(UserRepository.class),
            mock(NotificationOutboxService.class), transactions, "http://localhost:4200");

        assertThat(service.scan(today)).isZero();
        verify(orders).findByIdForUpdate(101L);
    }
}
