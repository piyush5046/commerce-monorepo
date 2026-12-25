package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerce.service.EmailNotificationDispatcher;
import com.example.commerce.service.PurchaseOrderFollowUpAlertScheduler;
import com.example.commerce.service.PurchaseOrderOverdueAlertScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
    "app.notifications.enabled=true",
    "spring.datasource.url=jdbc:h2:mem:purchase_overdue_scheduler_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
class PurchaseOrderOverdueSchedulerIntegrationTest {
    @Autowired PurchaseOrderOverdueAlertScheduler scheduler;
    @Autowired PurchaseOrderFollowUpAlertScheduler followUpScheduler;
    @Autowired EmailNotificationDispatcher dispatcher;

    @Test
    void enablesTheSchedulerAndDispatcherTogether() {
        assertThat(scheduler).isNotNull();
        assertThat(followUpScheduler).isNotNull();
        assertThat(dispatcher).isNotNull();
        scheduler.scanOverdueOrders();
        followUpScheduler.scanDueFollowUps();
    }
}
