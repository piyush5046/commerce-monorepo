package com.example.commerce.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OrderCsvExportServiceTest {
    @Test
    void quotesCsvAndNeutralizesSpreadsheetFormulas() {
        assertThat(OrderCsvExportService.text(null)).isEqualTo("\"\"");
        assertThat(OrderCsvExportService.text("plain, \"quoted\"\r\nnext")).isEqualTo("\"plain, \"\"quoted\"\"\r\nnext\"");
        for (String value : new String[] {
            "=1+1", " +1", "-1", "@test", "\ttext", "\r\n=1", "\u00a0=1", "\u200b=1", "＝1", "＋1", "＠test"
        }) {
            assertThat(OrderCsvExportService.text(value)).as(value).isEqualTo("\"'" + value + "\"");
        }
        assertThat(OrderCsvExportService.text("safe")).isEqualTo("\"safe\"");
    }
}
