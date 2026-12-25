package com.example.commerce;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=${SPRING_DATASOURCE_URL}",
    "spring.datasource.username=${DB_USERNAME}",
    "spring.datasource.password=${DB_PASSWORD}"
})
@EnabledIfSystemProperty(named = "mysql.integration", matches = "true")
@Import(InventoryPlanningConcurrencyIntegrationTest.SnapshotConfig.class)
class InventoryPlanningConcurrencyMysqlIntegrationTest extends InventoryPlanningConcurrencyIntegrationTest {}
