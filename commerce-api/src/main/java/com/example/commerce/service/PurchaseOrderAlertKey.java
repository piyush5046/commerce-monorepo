package com.example.commerce.service;

record PurchaseOrderAlertKey(long orderId, long generation, long adminId) {
    static PurchaseOrderAlertKey parse(String eventKey, String prefix) {
        if (eventKey == null || !eventKey.startsWith(prefix)) return null;
        String[] parts = eventKey.split(":", -1);
        if (parts.length != 4) return null;
        try {
            long orderId = Long.parseLong(parts[1]);
            long generation = Long.parseLong(parts[2]);
            long adminId = Long.parseLong(parts[3]);
            return orderId > 0 && generation >= 0 && adminId > 0
                ? new PurchaseOrderAlertKey(orderId, generation, adminId) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
