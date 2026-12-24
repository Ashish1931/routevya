package com.busbooking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically triggers {@link BookingExpirySweepService#sweepExpiredDrafts()}
 * using {@code fixedDelay} so overlapping sweeps cannot accumulate on one instance.
 */
@Component
@ConditionalOnProperty(
        prefix = "app.booking.expiry-sweep",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class BookingExpirySweepScheduler {

    private static final Logger log = LoggerFactory.getLogger(BookingExpirySweepScheduler.class);

    private final BookingExpirySweepService sweepService;

    public BookingExpirySweepScheduler(BookingExpirySweepService sweepService) {
        this.sweepService = sweepService;
    }

    @Scheduled(
            fixedDelayString = "${app.booking.expiry-sweep.interval-ms:60000}",
            initialDelayString = "${app.booking.expiry-sweep.initial-delay-ms:30000}"
    )
    public void runScheduledSweep() {
        try {
            sweepService.sweepExpiredDrafts();
        } catch (RuntimeException ex) {
            // Log exception class only so nested JDBC messages cannot expose hashes or PII.
            log.warn("Booking expiry sweep failed unexpectedly: type={}", ex.getClass().getName());
        }
    }
}
