package com.busbooking.service.payment;

import com.busbooking.config.PaymentProperties;
import com.busbooking.entity.Booking;
import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.Payment;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.PaymentStatus;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.exception.ConflictException;
import com.busbooking.exception.GoneException;
import com.busbooking.exception.ResourceNotFoundException;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.BookingSeatRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Isolated {@code REQUIRES_NEW} transaction helper for payment initiation.
 * Always locks {@code bus_schedules} FIRST before inspecting or inserting payments.
 */
@Service
public class PaymentInitiationTxService {

    private static final List<PaymentStatus> ACTIVE_PAYMENT_STATUSES = List.of(
            PaymentStatus.INITIATED,
            PaymentStatus.PENDING,
            PaymentStatus.CAPTURED
    );

    private final BusScheduleRepository scheduleRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentProperties paymentProperties;
    private final Clock clock;

    public PaymentInitiationTxService(
            BusScheduleRepository scheduleRepository,
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            PaymentRepository paymentRepository,
            PaymentProperties paymentProperties,
            Clock clock
    ) {
        this.scheduleRepository = scheduleRepository;
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.paymentRepository = paymentRepository;
        this.paymentProperties = paymentProperties;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PreparedInitiation prepareOrReplay(
            Long scheduleId,
            Long bookingId,
            String providerCode,
            String idempotencyKey,
            String requestFingerprint
    ) {
        // 1. Acquire parent schedule row lock FIRST (matches Phase 3D/3F lock ordering).
        BusSchedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("BOOKING_NOT_FOUND", "Booking not found."));

        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("BOOKING_NOT_FOUND", "Booking not found."));
        if (!booking.getSchedule().getId().equals(scheduleId)) {
            throw new ConflictException("BOOKING_CONFLICT", "Booking schedule changed unexpectedly.");
        }

        Instant nowUtc = clock.instant();

        // 2. Check idempotency key FIRST so retries return deterministic results.
        Optional<Payment> existingByKey = paymentRepository.findByBooking_IdAndIdempotencyKey(bookingId, idempotencyKey);
        if (existingByKey.isPresent()) {
            Payment existing = existingByKey.get();
            if (!existing.getRequestFingerprint().equals(requestFingerprint)) {
                throw new ConflictException(
                        "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST",
                        "This Idempotency-Key was already used with a different payment request."
                );
            }
            List<BookingSeat> existingSeats = bookingSeatRepository.findByBooking_Id(bookingId);
            boolean bookingEligible = isScheduleBookable(schedule, nowUtc)
                    && booking.getStatus() == BookingStatus.DRAFT
                    && booking.getExpiresAtUtc().isAfter(nowUtc)
                    && areSeatsStillHeld(existingSeats, scheduleId);
            return new PreparedInitiation(
                    existing.getId(),
                    existing.getPaymentRef(),
                    booking.getDisplayCode(),
                    existing.getProvider(),
                    existing.getProviderOrderId(),
                    existing.getAmountInr(),
                    existing.getAmountPaise(),
                    existing.getCurrency(),
                    existing.getStatus(),
                    booking.getExpiresAtUtc(),
                    existing.isSample(),
                    bookingEligible,
                    true
            );
        }

        // 3. Validate schedule eligibility from the locked row before any new attempt.
        if (schedule.getStatus() != ScheduleStatus.SCHEDULED) {
            throw new ConflictException(
                    "SCHEDULE_NOT_BOOKABLE",
                    "This bus schedule is no longer available for booking."
            );
        }
        if (!schedule.getDepartureAtUtc().isAfter(nowUtc)) {
            throw new GoneException(
                    "SCHEDULE_DEPARTED",
                    "This bus schedule has already departed."
            );
        }

        // 4. Validate booking and seat-hold invariants for a new payment attempt.
        if (booking.getStatus() == BookingStatus.EXPIRED
                || (booking.getStatus() == BookingStatus.DRAFT && !booking.getExpiresAtUtc().isAfter(nowUtc))) {
            throw new GoneException("BOOKING_DRAFT_EXPIRED", "This booking draft has expired.");
        }
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new ConflictException("BOOKING_CANCELLED", "This booking has been cancelled.");
        }
        if (booking.getStatus() != BookingStatus.DRAFT) {
            throw new ConflictException("BOOKING_NOT_DRAFT", "This booking is no longer an active draft.");
        }

        Instant minAllowedExpiry = nowUtc.plus(paymentProperties.minCheckoutBuffer());
        if (!booking.getExpiresAtUtc().isAfter(minAllowedExpiry)) {
            throw new ConflictException(
                    "PAYMENT_WINDOW_TOO_SHORT",
                    "Not enough time remains on this seat hold to start payment."
            );
        }

        List<BookingSeat> bookingSeats = bookingSeatRepository.findByBooking_Id(bookingId);
        if (!areSeatsStillHeld(bookingSeats, scheduleId)) {
            throw new ConflictException(
                    "SEAT_HOLD_INVALID",
                    "The seat hold for this booking is no longer active."
            );
        }

        // 4. Reject if another active/captured attempt already exists for this booking.
        List<Payment> activeAttempts = paymentRepository.findByBooking_IdAndStatusIn(bookingId, ACTIVE_PAYMENT_STATUSES);
        if (!activeAttempts.isEmpty()) {
            Payment active = activeAttempts.get(0);
            if (active.getStatus() == PaymentStatus.CAPTURED) {
                throw new ConflictException("PAYMENT_ALREADY_CAPTURED", "Payment has already been captured for this booking.");
            }
            throw new ConflictException(
                    "PAYMENT_ALREADY_IN_PROGRESS",
                    "A payment attempt is already in progress for this booking."
            );
        }

        // 5. Persist stable payment_ref in INITIATED BEFORE calling the external adapter.
        BigDecimal amountInr = booking.getTotalAmountInr();
        long amountPaise = PaymentCryptoAndMoney.toExactPaise(amountInr);
        String paymentRef = PaymentCryptoAndMoney.generatePaymentRef();

        Payment payment = paymentRepository.saveAndFlush(new Payment(
                paymentRef,
                booking,
                providerCode,
                idempotencyKey,
                requestFingerprint,
                amountInr,
                amountPaise,
                "INR",
                PaymentStatus.INITIATED,
                nowUtc,
                booking.isSample()
        ));

        return new PreparedInitiation(
                payment.getId(),
                payment.getPaymentRef(),
                booking.getDisplayCode(),
                payment.getProvider(),
                null,
                payment.getAmountInr(),
                payment.getAmountPaise(),
                payment.getCurrency(),
                payment.getStatus(),
                booking.getExpiresAtUtc(),
                payment.isSample(),
                true,
                false
        );
    }

    @Transactional(readOnly = true)
    public Optional<PreparedInitiation> findExistingByKey(Long bookingId, String idempotencyKey, String requestFingerprint) {
        Optional<Payment> existingOpt = paymentRepository.findByBooking_IdAndIdempotencyKey(bookingId, idempotencyKey);
        if (existingOpt.isEmpty()) {
            return Optional.empty();
        }
        Payment existing = existingOpt.get();
        if (!existing.getRequestFingerprint().equals(requestFingerprint)) {
            throw new ConflictException(
                    "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST",
                    "This Idempotency-Key was already used with a different payment request."
            );
        }
        Booking booking = existing.getBooking();
        BusSchedule schedule = booking.getSchedule();
        Instant nowUtc = clock.instant();
        List<BookingSeat> existingSeats = bookingSeatRepository.findByBooking_Id(bookingId);
        boolean bookingEligible = isScheduleBookable(schedule, nowUtc)
                && booking.getStatus() == BookingStatus.DRAFT
                && booking.getExpiresAtUtc().isAfter(nowUtc)
                && areSeatsStillHeld(existingSeats, schedule.getId());
        return Optional.of(new PreparedInitiation(
                existing.getId(),
                existing.getPaymentRef(),
                booking.getDisplayCode(),
                existing.getProvider(),
                existing.getProviderOrderId(),
                existing.getAmountInr(),
                existing.getAmountPaise(),
                existing.getCurrency(),
                existing.getStatus(),
                booking.getExpiresAtUtc(),
                existing.isSample(),
                bookingEligible,
                true
        ));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Payment markPending(Long paymentId, String providerOrderId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found."));
        Instant nowUtc = clock.instant();
        if (payment.getProviderOrderId() == null) {
            payment.setProviderOrderId(providerOrderId);
        }
        if (payment.getStatus() == PaymentStatus.INITIATED) {
            payment.setStatus(PaymentStatus.PENDING, nowUtc);
        }
        return paymentRepository.saveAndFlush(payment);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Payment markOrderCreationAmbiguous(Long paymentId, String reason) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found."));
        // Keep status as INITIATED so retries can recover any remote order created before timeout/drop.
        if (payment.getStatus() == PaymentStatus.INITIATED) {
            payment.setStatus(PaymentStatus.INITIATED, clock.instant());
            payment.setFailureReason(reason);
        }
        return paymentRepository.saveAndFlush(payment);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Payment markOrderCreationFailed(Long paymentId, String reason) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found."));
        if (payment.getStatus() == PaymentStatus.INITIATED) {
            payment.setStatus(PaymentStatus.FAILED, clock.instant());
            payment.setFailureReason(reason);
        }
        return paymentRepository.saveAndFlush(payment);
    }

    private static boolean isScheduleBookable(BusSchedule schedule, Instant nowUtc) {
        return schedule != null
                && schedule.getStatus() == ScheduleStatus.SCHEDULED
                && schedule.getDepartureAtUtc().isAfter(nowUtc);
    }

    private static boolean areSeatsStillHeld(List<BookingSeat> bookingSeats, Long scheduleId) {
        return bookingSeats != null
                && !bookingSeats.isEmpty()
                && bookingSeats.stream().allMatch(seat ->
                        seat.getAllocationStatus() == SeatAllocationStatus.HELD
                                && seat.getSchedule().getId().equals(scheduleId));
    }

    public record PreparedInitiation(
            Long paymentId,
            String paymentRef,
            String bookingDisplayCode,
            String provider,
            String providerOrderId,
            BigDecimal amountInr,
            long amountPaise,
            String currency,
            PaymentStatus status,
            Instant bookingExpiresAtUtc,
            boolean isSample,
            boolean bookingEligible,
            boolean replayed
    ) {}
}
