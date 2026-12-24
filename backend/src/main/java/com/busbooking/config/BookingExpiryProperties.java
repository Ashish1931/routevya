package com.busbooking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the background sweep that transitions abandoned expired
 * {@code DRAFT} bookings and their {@code HELD} seat allocations to {@code EXPIRED}.
 */
@ConfigurationProperties(prefix = "app.booking.expiry-sweep")
public record BookingExpiryProperties(
        boolean enabled,
        long intervalMs,
        long initialDelayMs,
        int batchSize
) {
    public static final long DEFAULT_INTERVAL_MS = 60_000L;
    public static final long DEFAULT_INITIAL_DELAY_MS = 30_000L;
    public static final int DEFAULT_BATCH_SIZE = 50;

    public BookingExpiryProperties {
        if (intervalMs <= 0) {
            intervalMs = DEFAULT_INTERVAL_MS;
        }
        if (initialDelayMs < 0) {
            initialDelayMs = DEFAULT_INITIAL_DELAY_MS;
        }
        if (batchSize <= 0) {
            batchSize = DEFAULT_BATCH_SIZE;
        }
    }
}
