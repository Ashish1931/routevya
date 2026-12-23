package com.busbooking.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;

class TimeConfigTest {

    @Test
    void clockBeanIsAlwaysUtcRegardlessOfJvmDefaultTimezone() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
            Clock clock = new TimeConfig().clock();
            assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
            assertThat(TimeConfig.TRAVEL_ZONE).isEqualTo(ZoneId.of("Asia/Kolkata"));
        } finally {
            TimeZone.setDefault(original);
        }
    }
}
