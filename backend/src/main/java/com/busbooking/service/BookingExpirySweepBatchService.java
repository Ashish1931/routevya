package com.busbooking.service;

import com.busbooking.entity.Booking;
import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.Payment;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.PaymentStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.BookingSeatRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.PaymentRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transitions expired {@code DRAFT} bookings and their {@code HELD} seat allocations
 * for a single schedule inside an isolated {@code REQUIRES_NEW} transaction.
 *
 * <p>Acquires {@code bus_schedules} FIRST using {@code FOR UPDATE SKIP LOCKED} to match
 * {@link BookingDraftAttemptService}'s lock ordering and avoid deadlocks or lock waits
 * against live booking-draft requests and peer sweep workers.</p>
 */
@Service
public class BookingExpirySweepBatchService {

    private static final List<PaymentStatus> CANCELLABLE_PAYMENT_STATUSES = List.of(
            PaymentStatus.INITIATED,
            PaymentStatus.PENDING
    );

    private final BusScheduleRepository scheduleRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final PaymentRepository paymentRepository;
    private final EntityManager entityManager;

    public BookingExpirySweepBatchService(
            BusScheduleRepository scheduleRepository,
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            PaymentRepository paymentRepository,
            EntityManager entityManager
    ) {
        this.scheduleRepository = scheduleRepository;
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.paymentRepository = paymentRepository;
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public SweepBatchResult expireDraftsForSchedule(
            Long scheduleId,
            List<Long> candidateBookingIds,
            Instant nowUtc
    ) {
        if (candidateBookingIds == null || candidateBookingIds.isEmpty()) {
            return SweepBatchResult.EMPTY;
        }

        // 1. Lock the parent schedule first with SKIP LOCKED to stay deadlock-free.
        Optional<BusSchedule> lockedSchedule = scheduleRepository.findByIdForUpdateSkipLocked(scheduleId);
        if (lockedSchedule.isEmpty()) {
            return SweepBatchResult.SKIPPED;
        }

        // 2. Re-verify eligibility under lock so only truly expired DRAFT bookings transition.
        List<Booking> expiredDrafts = bookingRepository.findExpiredDraftsByIdsAndSchedule(
                candidateBookingIds,
                scheduleId,
                BookingStatus.DRAFT,
                nowUtc
        );
        if (expiredDrafts.isEmpty()) {
            return SweepBatchResult.EMPTY;
        }

        for (Booking booking : expiredDrafts) {
            booking.setStatus(BookingStatus.EXPIRED);
        }
        entityManager.flush();

        // 3. Transition only HELD allocations belonging to those newly expired drafts.
        //    CONFIRMED, CANCELLED, RELEASED, and previously EXPIRED rows are untouched.
        List<Long> expiredBookingIds = expiredDrafts.stream()
                .map(Booking::getId)
                .toList();
        List<BookingSeat> heldAllocations = bookingSeatRepository.findByBooking_IdInAndAllocationStatus(
                expiredBookingIds,
                SeatAllocationStatus.HELD
        );
        for (BookingSeat allocation : heldAllocations) {
            allocation.setAllocationStatus(SeatAllocationStatus.EXPIRED);
        }
        if (!heldAllocations.isEmpty()) {
            entityManager.flush();
        }

        // 4. Cancel only INITIATED / PENDING payment attempts for those expired drafts.
        //    Never overwrite CAPTURED, REFUND_PENDING, or REFUNDED payment rows.
        List<Payment> cancellablePayments = paymentRepository.findByBooking_IdInAndStatusIn(
                expiredBookingIds,
                CANCELLABLE_PAYMENT_STATUSES
        );
        for (Payment payment : cancellablePayments) {
            payment.setStatus(PaymentStatus.CANCELLED, nowUtc);
            payment.setFailureReason("HOLD_EXPIRED");
        }
        if (!cancellablePayments.isEmpty()) {
            entityManager.flush();
        }

        return new SweepBatchResult(expiredDrafts.size(), heldAllocations.size(), false);
    }

    public record SweepBatchResult(int expiredBookings, int expiredAllocations, boolean skipped) {
        public static final SweepBatchResult EMPTY = new SweepBatchResult(0, 0, false);
        public static final SweepBatchResult SKIPPED = new SweepBatchResult(0, 0, true);
    }
}
