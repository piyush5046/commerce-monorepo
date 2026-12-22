package com.example.commerce;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
    "app.payment.provider=mock",
    "app.stripe.webhook-secret=test_webhook_secret",
    "spring.datasource.url=${SPRING_DATASOURCE_URL}",
    "spring.datasource.username=${DB_USERNAME}",
    "spring.datasource.password=${DB_PASSWORD}"
})
@EnabledIfSystemProperty(named = "mysql.integration", matches = "true")
class OrderActivityMysqlIntegrationTest extends ReturnRequestIntegrationTest {}
