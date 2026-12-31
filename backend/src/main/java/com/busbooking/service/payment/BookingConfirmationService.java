package com.busbooking.service.payment;

import com.busbooking.entity.Booking;
import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.Payment;
import com.busbooking.entity.PaymentEvent;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.PaymentEventProcessingStatus;
import com.busbooking.entity.enums.PaymentStatus;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.BookingSeatRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.PaymentEventRepository;
import com.busbooking.repository.PaymentRepository;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderEventType;
import com.busbooking.service.payment.PaymentProviderAdapter.VerifiedWebhookEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stage B — sole authority allowed to transition a booking from {@code DRAFT} to
 * {@code CONFIRMED} (and seats from {@code HELD} to {@code CONFIRMED}).
 *
 * <p>Always invoked through a separate Spring bean proxy with {@link Propagation#REQUIRES_NEW}.
 * Acquires {@code bus_schedules} via {@code findByIdForUpdate} as its <strong>first</strong>
 * database operation, then reloads and revalidates event, payment, booking, and seat rows.</p>
 */
@Service
public class BookingConfirmationService {

    public static final String REASON_CAPTURED_AFTER_HOLD_EXPIRY = "CAPTURED_AFTER_HOLD_EXPIRY";
    public static final String REASON_CAPTURED_BOOKING_INELIGIBLE = "CAPTURED_BOOKING_INELIGIBLE";
    public static final String REASON_PROVIDER_FAILED = "PROVIDER_PAYMENT_FAILED";
    public static final String REASON_PROVIDER_CANCELLED = "PROVIDER_PAYMENT_CANCELLED";

    private final BusScheduleRepository scheduleRepository;
    private final PaymentEventRepository eventRepository;
    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final Clock clock;

    public BookingConfirmationService(
            BusScheduleRepository scheduleRepository,
            PaymentEventRepository eventRepository,
            PaymentRepository paymentRepository,
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            Clock clock
    ) {
        this.scheduleRepository = scheduleRepository;
        this.eventRepository = eventRepository;
        this.paymentRepository = paymentRepository;
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ConfirmationResult processVerifiedEvent(
            Long eventId,
            Long expectedScheduleId,
            Long expectedPaymentId,
            VerifiedWebhookEvent verifiedEvent
    ) {
        // 1. FIRST DB operation: lock parent bus_schedules row (zero prior reads in this tx).
        BusSchedule schedule = scheduleRepository.findByIdForUpdate(expectedScheduleId).orElse(null);
        if (schedule == null) {
            return markEventNeedsReview(eventId, clock.instant());
        }

        Instant nowUtc = clock.instant();

        // 2. Acquire write lock on payment event AFTER bus_schedules lock (strict acyclic order:
        //    bus_schedules -> payment_events). Only RECEIVED may proceed into payment/booking mutation.
        PaymentEvent event = eventRepository.findByIdForUpdate(eventId).orElse(null);
        if (event == null) {
            return ConfirmationResult.NEEDS_REVIEW;
        }
        if (event.getProcessingStatus() == PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW) {
            return ConfirmationResult.NEEDS_REVIEW;
        }
        if (event.getProcessingStatus() == PaymentEventProcessingStatus.PROCESSED
                || event.getProcessingStatus() == PaymentEventProcessingStatus.IGNORED) {
            return ConfirmationResult.NOOP_ALREADY_PROCESSED;
        }
        if (event.getProcessingStatus() != PaymentEventProcessingStatus.RECEIVED) {
            return ConfirmationResult.NEEDS_REVIEW;
        }

        // 3. Reload payment, booking, and seat allocations fresh AFTER both locks are held.

        Payment payment = paymentRepository.findById(expectedPaymentId).orElse(null);
        if (payment == null) {
            event.markProcessed(PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW, nowUtc);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.NEEDS_REVIEW;
        }

        Booking booking = bookingRepository.findById(payment.getBooking().getId()).orElse(null);
        if (booking == null || !booking.getSchedule().getId().equals(expectedScheduleId)) {
            event.markProcessed(PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW, nowUtc);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.NEEDS_REVIEW;
        }

        // 3. Revalidate correlation identifiers against persisted payment under lock.
        if (!correlationMatches(event, payment)) {
            event.markProcessed(PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW, nowUtc);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.NEEDS_REVIEW;
        }

        // 4. Verify authoritative amount (exact INR -> paise) and currency.
        long bookingAmountPaise = PaymentCryptoAndMoney.toExactPaise(booking.getTotalAmountInr());
        if (!"INR".equalsIgnoreCase(verifiedEvent.currency())
                || !"INR".equalsIgnoreCase(payment.getCurrency())
                || verifiedEvent.amountPaise() != payment.getAmountPaise()
                || payment.getAmountPaise() != bookingAmountPaise) {
            event.markProcessed(PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW, nowUtc);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.NEEDS_REVIEW;
        }

        // 5. Link payment_id ONLY after correlation, amount, and currency verification succeed.
        event.setPayment(payment);
        if (payment.getProviderOrderId() == null && verifiedEvent.providerOrderId() != null) {
            payment.setProviderOrderId(verifiedEvent.providerOrderId());
        }
        if (payment.getProviderPaymentId() == null && verifiedEvent.providerPaymentId() != null) {
            payment.setProviderPaymentId(verifiedEvent.providerPaymentId());
        }

        ProviderEventType eventType = verifiedEvent.eventType();
        if (eventType == ProviderEventType.CAPTURED) {
            return handleCaptured(event, payment, booking, schedule, verifiedEvent, nowUtc);
        }
        if (eventType == ProviderEventType.FAILED) {
            return handleNonCaptureTerminal(event, payment, PaymentStatus.FAILED, REASON_PROVIDER_FAILED, nowUtc);
        }
        if (eventType == ProviderEventType.CANCELLED) {
            return handleNonCaptureTerminal(event, payment, PaymentStatus.CANCELLED, REASON_PROVIDER_CANCELLED, nowUtc);
        }

        // PENDING: never downgrade stronger/terminal states.
        if (payment.getStatus() == PaymentStatus.INITIATED) {
            payment.setStatus(PaymentStatus.PENDING, nowUtc);
            event.markProcessed(PaymentEventProcessingStatus.PROCESSED, nowUtc);
            paymentRepository.saveAndFlush(payment);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.UPDATED_PENDING;
        }
        event.markProcessed(PaymentEventProcessingStatus.IGNORED, nowUtc);
        eventRepository.saveAndFlush(event);
        return ConfirmationResult.IGNORED_STALE;
    }

    private ConfirmationResult handleCaptured(
            PaymentEvent event,
            Payment payment,
            Booking booking,
            BusSchedule schedule,
            VerifiedWebhookEvent verifiedEvent,
            Instant nowUtc
    ) {
        // Record real capture fact even if local payment attempt was previously CANCELLED/FAILED.
        if (payment.getCapturedAtUtc() == null) {
            payment.setCapturedAtUtc(verifiedEvent.occurredAtUtc() != null ? verifiedEvent.occurredAtUtc() : nowUtc);
        }

        if (payment.getStatus() == PaymentStatus.REFUND_PENDING || payment.getStatus() == PaymentStatus.REFUNDED) {
            event.markProcessed(PaymentEventProcessingStatus.IGNORED, nowUtc);
            paymentRepository.saveAndFlush(payment);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.NOOP_ALREADY_PROCESSED;
        }

        if (booking.getStatus() == BookingStatus.CONFIRMED && payment.getStatus() == PaymentStatus.CAPTURED) {
            event.markProcessed(PaymentEventProcessingStatus.PROCESSED, nowUtc);
            paymentRepository.saveAndFlush(payment);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.NOOP_ALREADY_PROCESSED;
        }

        List<BookingSeat> bookingSeats = bookingSeatRepository.findByBooking_Id(booking.getId());
        boolean allSeatsStillHeld = !bookingSeats.isEmpty()
                && bookingSeats.stream().allMatch(bs -> bs.getAllocationStatus() == SeatAllocationStatus.HELD);
        boolean bookingStillDraftAndUnexpired = booking.getStatus() == BookingStatus.DRAFT
                && booking.getExpiresAtUtc().isAfter(nowUtc);
        boolean scheduleStillBookable = schedule.getStatus() == ScheduleStatus.SCHEDULED
                && schedule.getDepartureAtUtc().isAfter(nowUtc);

        if (bookingStillDraftAndUnexpired && scheduleStillBookable && allSeatsStillHeld) {
            // Outcome A: Eligible -> atomic confirmation.
            payment.setStatus(PaymentStatus.CAPTURED, nowUtc);
            payment.setFailureReason(null);
            booking.setStatus(BookingStatus.CONFIRMED);
            for (BookingSeat seat : bookingSeats) {
                seat.setAllocationStatus(SeatAllocationStatus.CONFIRMED);
            }
            event.markProcessed(PaymentEventProcessingStatus.PROCESSED, nowUtc);
            paymentRepository.saveAndFlush(payment);
            bookingRepository.saveAndFlush(booking);
            bookingSeatRepository.saveAllAndFlush(bookingSeats);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.CONFIRMED;
        }

        // Outcome B: Ineligible (late capture after expiry, cancelled, or seat lost).
        // Preserve verified capture facts and record FULL REFUND obligation without touching
        // the expired/cancelled booking or another customer's seat allocation.
        String reason = (booking.getStatus() == BookingStatus.EXPIRED
                || (booking.getStatus() == BookingStatus.DRAFT && !booking.getExpiresAtUtc().isAfter(nowUtc))
                || !allSeatsStillHeld)
                ? REASON_CAPTURED_AFTER_HOLD_EXPIRY
                : REASON_CAPTURED_BOOKING_INELIGIBLE;

        payment.setStatus(PaymentStatus.REFUND_PENDING, nowUtc);
        payment.setFailureReason(reason);
        event.markProcessed(PaymentEventProcessingStatus.PROCESSED, nowUtc);
        paymentRepository.saveAndFlush(payment);
        eventRepository.saveAndFlush(event);
        return ConfirmationResult.MARKED_REFUND_PENDING;
    }

    private ConfirmationResult handleNonCaptureTerminal(
            PaymentEvent event,
            Payment payment,
            PaymentStatus target,
            String reason,
            Instant nowUtc
    ) {
        if (payment.getStatus() == PaymentStatus.CAPTURED
                || payment.getStatus() == PaymentStatus.REFUND_PENDING
                || payment.getStatus() == PaymentStatus.REFUNDED) {
            event.markProcessed(PaymentEventProcessingStatus.IGNORED, nowUtc);
            eventRepository.saveAndFlush(event);
            return ConfirmationResult.IGNORED_STALE;
        }
        payment.setStatus(target, nowUtc);
        payment.setFailureReason(reason);
        event.markProcessed(PaymentEventProcessingStatus.PROCESSED, nowUtc);
        paymentRepository.saveAndFlush(payment);
        eventRepository.saveAndFlush(event);
        return target == PaymentStatus.FAILED ? ConfirmationResult.UPDATED_FAILED : ConfirmationResult.UPDATED_CANCELLED;
    }

    private ConfirmationResult markEventNeedsReview(Long eventId, Instant nowUtc) {
        eventRepository.transitionStatusIfExpected(
                eventId,
                PaymentEventProcessingStatus.RECEIVED,
                PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW,
                nowUtc
        );
        return ConfirmationResult.NEEDS_REVIEW;
    }

    private static boolean correlationMatches(PaymentEvent event, Payment payment) {
        if (!event.getProvider().equalsIgnoreCase(payment.getProvider())) {
            return false;
        }
        if (event.getPaymentRef() != null && !event.getPaymentRef().equals(payment.getPaymentRef())) {
            return false;
        }
        if (event.getProviderOrderId() != null
                && payment.getProviderOrderId() != null
                && !event.getProviderOrderId().equals(payment.getProviderOrderId())) {
            return false;
        }
        if (event.getProviderPaymentId() != null
                && payment.getProviderPaymentId() != null
                && !event.getProviderPaymentId().equals(payment.getProviderPaymentId())) {
            return false;
        }
        return true;
    }

    public enum ConfirmationResult {
        CONFIRMED,
        MARKED_REFUND_PENDING,
        UPDATED_PENDING,
        UPDATED_FAILED,
        UPDATED_CANCELLED,
        IGNORED_STALE,
        NOOP_ALREADY_PROCESSED,
        NEEDS_REVIEW
    }
}
