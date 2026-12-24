package com.busbooking.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring scheduling only when the booking expiry sweep is enabled.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
        prefix = "app.booking.expiry-sweep",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class SchedulingConfig {
}
