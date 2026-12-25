package com.example.commerce;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=${SPRING_DATASOURCE_URL}",
    "spring.datasource.username=${DB_USERNAME}",
    "spring.datasource.password=${DB_PASSWORD}"
})
@EnabledIfSystemProperty(named = "mysql.integration", matches = "true")
class PurchaseOrderFollowUpAlertMysqlIntegrationTest extends PurchaseOrderFollowUpAlertIntegrationTest {}
