package com.busbooking.dto;

import java.time.Instant;

public record HealthResponse(
        String status,
        String service,
        String dataMode,
        DatabaseStatus database,
        Instant timestamp
) {
    public record DatabaseStatus(String status, String product) {}
}
