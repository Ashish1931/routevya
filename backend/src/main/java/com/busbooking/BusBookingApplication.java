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
        // Standardize JVM default timezone to UTC so MySQL Connector/J DATE (LocalDate)
        // and DATETIME(3) (Instant) columns never shift across host OS timezones (e.g. IST).
        // Traveler-facing dates/display explicitly use TimeConfig.TRAVEL_ZONE (Asia/Kolkata).
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
    }

    public static void main(String[] args) {
        SpringApplication.run(BusBookingApplication.class, args);
    }
}
