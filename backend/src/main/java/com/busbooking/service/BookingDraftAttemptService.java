package com.busbooking.service;

import com.busbooking.config.AppProperties;
import com.busbooking.config.TimeConfig;
import com.busbooking.dto.BookingDraftResponse;
import com.busbooking.dto.BookingDraftSeatDto;
import com.busbooking.dto.CreateBookingDraftRequest;
import com.busbooking.dto.PassengerSeatRequest;
import com.busbooking.dto.SeatAvailabilityStatus;
import com.busbooking.entity.Booking;
import com.busbooking.entity.BookingPassenger;
import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.Payment;
import com.busbooking.entity.Seat;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.PaymentStatus;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.exception.BadRequestException;
import com.busbooking.exception.ConflictException;
import com.busbooking.exception.ResourceNotFoundException;
import com.busbooking.repository.BookingPassengerRepository;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.BookingSeatRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.PaymentRepository;
import com.busbooking.repository.SeatRepository;
import com.busbooking.repository.projection.SeatAllocationView;
import com.busbooking.service.BookingDraftService.DraftCreationResult;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Executes a single isolated transaction attempt for creating a booking draft.
 *
 * <p>Always runs with {@link Propagation#REQUIRES_NEW} so any unique-identifier collision
 * on {@code uk_bookings_display_code} or {@code uk_bookings_access_token_hash} rolls back
 * cleanly and leaves zero partial booking, passenger, or seat rows before the coordinator
 * ({@link BookingDraftService}) retries with fresh identifiers.</p>
 */
@Service
public class BookingDraftAttemptService {

    static final String DRAFT_NOTE =
            "Booking draft only. Not confirmed and no payment processed. Store X-Booking-Token safely.";

    private final BusScheduleRepository scheduleRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final BookingPassengerRepository passengerRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final PaymentRepository paymentRepository;
    private final BookingTokenService tokenService;
    private final EntityManager entityManager;
    private final AppProperties appProperties;
    private final Clock clock;
    private final Duration draftHoldDuration;

    public BookingDraftAttemptService(
            BusScheduleRepository scheduleRepository,
            SeatRepository seatRepository,
            BookingRepository bookingRepository,
            BookingPassengerRepository passengerRepository,
            BookingSeatRepository bookingSeatRepository,
            PaymentRepository paymentRepository,
            BookingTokenService tokenService,
            EntityManager entityManager,
            AppProperties appProperties,
            Clock clock,
            @Value("${app.booking.draft-hold-duration:PT15M}") Duration draftHoldDuration
    ) {
        if (draftHoldDuration == null || draftHoldDuration.isZero() || draftHoldDuration.isNegative()) {
            throw new IllegalArgumentException("app.booking.draft-hold-duration must be positive.");
        }
        this.scheduleRepository = scheduleRepository;
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
        this.passengerRepository = passengerRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.paymentRepository = paymentRepository;
        this.tokenService = tokenService;
        this.entityManager = entityManager;
        this.appProperties = appProperties;
        this.clock = clock;
        this.draftHoldDuration = draftHoldDuration;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DraftCreationResult createDraftAttempt(CreateBookingDraftRequest request) {
        // 1. Acquire exclusive schedule lock FIRST (before any other read in this transaction).
        BusSchedule schedule = scheduleRepository.findByIdForUpdate(request.scheduleId())
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found with id: " + request.scheduleId()));

        Instant nowUtc = clock.instant();
        BusRoute route = schedule.getRoute();
        Bus bus = schedule.getBus();

        // 2. Validate schedule, route, and city eligibility.
        if (schedule.getStatus() != ScheduleStatus.SCHEDULED
                || !route.isActive()
                || !route.getOriginCity().isActive()
                || !route.getDestinationCity().isActive()) {
            throw new ConflictException("SCHEDULE_NOT_BOOKABLE", "This schedule is not available for booking.");
        }
        if (!schedule.getDepartureAtUtc().isAfter(nowUtc)) {
            throw new ConflictException("SCHEDULE_DEPARTED", "This schedule has already departed.");
        }

        // 3. Validate physical seat layout consistency (same invariant as Phase 3C).
        List<Seat> physicalSeats = seatRepository.findByBus_IdOrderByDeckAscRowNumAscColNumAsc(bus.getId());
        if (bus.getTotalSeats() != physicalSeats.size()) {
            throw new ConflictException(
                    "SEAT_LAYOUT_NOT_CONFIGURED",
                    "Seat layout is not fully configured for this schedule."
            );
        }

        Map<Long, Seat> seatById = new HashMap<>(physicalSeats.size());
        for (Seat seat : physicalSeats) {
            seatById.put(seat.getId(), seat);
        }

        // 4. Validate requested seats: no duplicates, every seat exists on this schedule's bus.
        Set<Long> requestedSeatIds = new HashSet<>();
        for (PassengerSeatRequest passengerReq : request.passengers()) {
            Long seatId = passengerReq.seatId();
            if (!requestedSeatIds.add(seatId)) {
                throw new BadRequestException(
                        "DUPLICATE_SEAT_SELECTION",
                        "Duplicate seat selected in booking request: " + seatId
                );
            }
            if (!seatById.containsKey(seatId)) {
                throw new BadRequestException(
                        "INVALID_SEAT_SELECTION",
                        "Selected seat does not belong to this schedule's bus: " + seatId
                );
            }
        }

        // 5. Reconcile expired DRAFT bookings and all stale active allocations (HELD/CONFIRMED)
        //    belonging to EXPIRED or CANCELLED bookings on this schedule.
        reconcileStaleAllocationsForSchedule(schedule.getId(), nowUtc);

        // 6. Re-read fresh active allocations after reconciliation flush.
        List<SeatAllocationView> activeAllocations =
                bookingSeatRepository.findActiveAllocationViews(schedule.getId(), bus.getId());
        Set<Long> unavailableSeatIds = new HashSet<>();
        for (SeatAllocationView allocation : activeAllocations) {
            if (SeatAvailabilityService.resolveStatus(allocation, nowUtc) != SeatAvailabilityStatus.AVAILABLE) {
                unavailableSeatIds.add(allocation.seatId());
            }
        }

        for (Long seatId : requestedSeatIds) {
            if (unavailableSeatIds.contains(seatId)) {
                Seat seat = seatById.get(seatId);
                throw new ConflictException(
                        "SEAT_ALREADY_UNAVAILABLE",
                        "Seat " + seat.getSeatCode() + " is already held or booked."
                );
            }
        }

        // 7. Compute authoritative fare and 15-minute expiry strictly on the server.
        BigDecimal unitFare = schedule.getBaseFareInr();
        BigDecimal totalAmount = unitFare.multiply(BigDecimal.valueOf(request.passengers().size()));
        Instant expiresAtUtc = nowUtc.plus(draftHoldDuration);

        boolean isSample = schedule.isSample()
                || bus.isSample()
                || bus.getOperator().isSample()
                || route.isSample();

        // Fresh identifiers per attempt (plaintext token never stored or logged).
        String plaintextToken = tokenService.generateAccessToken();
        String tokenHash = tokenService.sha256Hex(plaintextToken);
        String displayCode = tokenService.generateDisplayCode();

        // 8. Persist booking draft, passengers, and HELD seat allocations atomically.
        Booking booking = bookingRepository.saveAndFlush(new Booking(
                displayCode,
                tokenHash,
                schedule,
                BookingStatus.DRAFT,
                request.contactEmail().trim(),
                request.contactPhone().trim(),
                totalAmount,
                nowUtc,
                expiresAtUtc,
                isSample
        ));

        List<BookingDraftSeatDto> seatDtos = new ArrayList<>(request.passengers().size());
        for (PassengerSeatRequest passengerReq : request.passengers()) {
            Seat seat = seatById.get(passengerReq.seatId());
            String trimmedName = passengerReq.fullName().trim();

            BookingPassenger passenger = passengerRepository.save(new BookingPassenger(
                    booking,
                    trimmedName,
                    passengerReq.age(),
                    passengerReq.gender()
            ));

            bookingSeatRepository.save(new BookingSeat(
                    booking,
                    schedule,
                    bus,
                    seat,
                    passenger,
                    unitFare,
                    SeatAllocationStatus.HELD
            ));

            seatDtos.add(new BookingDraftSeatDto(
                    seat.getId(),
                    seat.getSeatCode(),
                    seat.getDeck(),
                    seat.getSeatType(),
                    trimmedName,
                    unitFare
            ));
        }

        // Flush inside REQUIRES_NEW so all constraint checks run before returning the token.
        entityManager.flush();

        String dataMode = appProperties.dataMode() != null && !appProperties.dataMode().isBlank()
                ? appProperties.dataMode()
                : "SAMPLE";

        BookingDraftResponse response = new BookingDraftResponse(
                booking.getDisplayCode(),
                booking.getStatus(),
                dataMode,
                isSample,
                schedule.getId(),
                schedule.getServiceDate(),
                TimeConfig.TRAVEL_ZONE.getId(),
                schedule.getDepartureAtUtc(),
                schedule.getArrivalAtUtc(),
                totalAmount,
                nowUtc,
                expiresAtUtc,
                draftHoldDuration.toSeconds(),
                seatDtos,
                true,
                DRAFT_NOTE
        );

        return new DraftCreationResult(response, plaintextToken);
    }

    private void reconcileStaleAllocationsForSchedule(Long scheduleId, Instant nowUtc) {
        List<Booking> expiredDrafts = bookingRepository.findBySchedule_IdAndStatusAndExpiresAtUtcLessThanEqual(
                scheduleId, BookingStatus.DRAFT, nowUtc
        );
        for (Booking draft : expiredDrafts) {
            draft.setStatus(BookingStatus.EXPIRED);
        }
        if (!expiredDrafts.isEmpty()) {
            List<Long> expiredIds = expiredDrafts.stream().map(Booking::getId).toList();
            List<Payment> cancellable = paymentRepository.findByBooking_IdInAndStatusIn(
                    expiredIds,
                    List.of(PaymentStatus.INITIATED, PaymentStatus.PENDING)
            );
            for (Payment payment : cancellable) {
                payment.setStatus(PaymentStatus.CANCELLED, nowUtc);
                payment.setFailureReason("HOLD_EXPIRED");
            }
            entityManager.flush();
        }

        List<BookingSeat> staleActive = bookingSeatRepository.findStaleActiveAllocationsForSchedule(scheduleId);
        for (BookingSeat allocation : staleActive) {
            if (allocation.getBooking().getStatus() == BookingStatus.CANCELLED) {
                allocation.setAllocationStatus(SeatAllocationStatus.RELEASED);
            } else {
                allocation.setAllocationStatus(SeatAllocationStatus.EXPIRED);
            }
        }
        if (!staleActive.isEmpty()) {
            entityManager.flush();
        }
    }
}
