package com.busbooking.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Standardizes authoritative UTC timekeeping for persistence and expiry logic.
 * Traveler-facing dates (such as {@code service_date}) use {@link #TRAVEL_ZONE}.
 */
@Configuration
public class TimeConfig {

    public static final ZoneId TRAVEL_ZONE = ZoneId.of("Asia/Kolkata");

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
