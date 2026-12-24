package com.busbooking.service;

import com.busbooking.config.BookingExpiryProperties;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.projection.ExpiredDraftRef;
import com.busbooking.service.BookingExpirySweepBatchService.SweepBatchResult;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Bounded, idempotent coordinator for expiring abandoned {@code DRAFT} bookings
 * and releasing their {@code HELD} seat allocations in ascending schedule-ID order.
 */
@Service
public class BookingExpirySweepService {

    private static final Logger log = LoggerFactory.getLogger(BookingExpirySweepService.class);

    private final BookingRepository bookingRepository;
    private final BookingExpirySweepBatchService batchService;
    private final BookingExpiryProperties properties;
    private final Clock clock;

    public BookingExpirySweepService(
            BookingRepository bookingRepository,
            BookingExpirySweepBatchService batchService,
            BookingExpiryProperties properties,
            Clock clock
    ) {
        this.bookingRepository = bookingRepository;
        this.batchService = batchService;
        this.properties = properties;
        this.clock = clock;
    }

    public SweepResult sweepExpiredDrafts() {
        Instant nowUtc = clock.instant();
        int batchSize = properties.batchSize();

        List<ExpiredDraftRef> candidates = bookingRepository.findExpiredDraftRefs(
                BookingStatus.DRAFT,
                nowUtc,
                PageRequest.of(0, batchSize)
        );
        if (candidates.isEmpty()) {
            return new SweepResult(0, 0, 0, 0);
        }

        // Group candidates in ascending scheduleId order for deterministic lock ordering.
        Map<Long, List<Long>> bookingIdsBySchedule = new TreeMap<>();
        for (ExpiredDraftRef ref : candidates) {
            bookingIdsBySchedule
                    .computeIfAbsent(ref.scheduleId(), ignored -> new ArrayList<>())
                    .add(ref.bookingId());
        }

        int expiredBookings = 0;
        int expiredAllocations = 0;
        int skippedSchedules = 0;

        for (Map.Entry<Long, List<Long>> entry : bookingIdsBySchedule.entrySet()) {
            try {
                SweepBatchResult batch = batchService.expireDraftsForSchedule(
                        entry.getKey(),
                        entry.getValue(),
                        nowUtc
                );
                expiredBookings += batch.expiredBookings();
                expiredAllocations += batch.expiredAllocations();
                if (batch.skipped()) {
                    skippedSchedules++;
                }
            } catch (PessimisticLockingFailureException ex) {
                skippedSchedules++;
            }
        }

        if (expiredBookings > 0 || expiredAllocations > 0 || skippedSchedules > 0) {
            log.info(
                    "Booking expiry sweep completed: expiredBookings={} expiredAllocations={} skippedSchedules={}",
                    expiredBookings,
                    expiredAllocations,
                    skippedSchedules
            );
        }

        return new SweepResult(candidates.size(), expiredBookings, expiredAllocations, skippedSchedules);
    }

    public record SweepResult(
            int candidatesFound,
            int expiredBookings,
            int expiredAllocations,
            int skippedSchedules
    ) {}
}
