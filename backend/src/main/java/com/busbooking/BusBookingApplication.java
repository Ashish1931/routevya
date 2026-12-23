package com.busbooking;

import java.time.ZoneOffset;
import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class BusBookingApplication {

    static {
        ensureUtcDefaultTimezone();
    }

    /**
     * Standardizes JVM default timezone to UTC before any JDBC driver initializes so
     * MySQL Connector/J DATE (LocalDate) and DATETIME(3) (Instant) values never shift
     * across host OS timezones (e.g. Asia/Kolkata). Traveler-facing dates explicitly
     * use TimeConfig.TRAVEL_ZONE (Asia/Kolkata).
     */
    public static void ensureUtcDefaultTimezone() {
        System.setProperty("user.timezone", "UTC");
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
    }

    public static void main(String[] args) {
        SpringApplication.run(BusBookingApplication.class, args);
    }
}
