package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.busbooking.BusBookingApplication;
import com.busbooking.config.BookingExpiryProperties;
import com.busbooking.dto.CreateBookingDraftRequest;
import com.busbooking.dto.PassengerSeatRequest;
import com.busbooking.entity.Booking;
import com.busbooking.entity.BookingPassenger;
import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusOperator;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.City;
import com.busbooking.entity.Seat;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.PassengerGender;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.entity.enums.SeatDeck;
import com.busbooking.entity.enums.SeatType;
import com.busbooking.repository.BookingPassengerRepository;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.BookingSeatRepository;
import com.busbooking.repository.BusOperatorRepository;
import com.busbooking.repository.BusRepository;
import com.busbooking.repository.BusRouteRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.CityRepository;
import com.busbooking.repository.SeatRepository;
import com.busbooking.service.BookingExpirySweepService.SweepResult;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = "app.booking.expiry-sweep.batch-size=2")
@ActiveProfiles("test")
class BookingExpirySweepIntegrationTest {

    static {
        BusBookingApplication.ensureUtcDefaultTimezone();
    }

    private static final Instant FIXED_NOW_UTC = Instant.parse("2027-01-10T10:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedSweepClock() {
            return Clock.fixed(FIXED_NOW_UTC, ZoneOffset.UTC);
        }
    }

    @Autowired private CityRepository cityRepository;
    @Autowired private BusOperatorRepository operatorRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private BusRouteRepository routeRepository;
    @Autowired private BusScheduleRepository scheduleRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingPassengerRepository passengerRepository;
    @Autowired private BookingSeatRepository bookingSeatRepository;
    @Autowired private BookingTokenService tokenService;
    @Autowired private BookingExpirySweepService sweepService;
    @Autowired private BookingExpirySweepBatchService batchService;
    @Autowired private BookingDraftService bookingDraftService;

    private Bus bus;
    private BusSchedule scheduleA;
    private BusSchedule scheduleB;
    private Seat l1, l2, l3, l4, l5, l6;

    @BeforeEach
    void setUp() {
        cleanAll();
        City pnq = cityRepository.save(new City("PNQ", "Pune", "Maharashtra", true));
        City bom = cityRepository.save(new City("BOM", "Mumbai", "Maharashtra", true));
        BusOperator op = operatorRepository.save(new BusOperator("OP_SWP", "Sweep Coach", "Test", true));
        bus = busRepository.save(new Bus(op, "SWP-BUS-1", "Sleeper", BusType.AC_SLEEPER, 6, "[]", true));
        l1 = seatRepository.save(new Seat(bus, "L1", SeatDeck.LOWER, SeatType.SLEEPER, 1, 1));
        l2 = seatRepository.save(new Seat(bus, "L2", SeatDeck.LOWER, SeatType.SLEEPER, 1, 2));
        l3 = seatRepository.save(new Seat(bus, "L3", SeatDeck.LOWER, SeatType.SLEEPER, 2, 1));
        l4 = seatRepository.save(new Seat(bus, "L4", SeatDeck.LOWER, SeatType.SLEEPER, 2, 2));
        l5 = seatRepository.save(new Seat(bus, "L5", SeatDeck.LOWER, SeatType.SLEEPER, 3, 1));
        l6 = seatRepository.save(new Seat(bus, "L6", SeatDeck.LOWER, SeatType.SLEEPER, 3, 2));
        BusRoute route = routeRepository.save(new BusRoute(pnq, bom, 150, 210, true, true));
        scheduleA = scheduleRepository.save(new BusSchedule(
                route, bus, LocalDate.of(2027, 1, 15),
                Instant.parse("2027-01-15T01:30:00Z"),
                Instant.parse("2027-01-15T05:00:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));
        scheduleB = scheduleRepository.save(new BusSchedule(
                route, bus, LocalDate.of(2027, 1, 16),
                Instant.parse("2027-01-16T01:30:00Z"),
                Instant.parse("2027-01-16T05:00:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));
    }

    @AfterEach
    void tearDown() {
        cleanAll();
    }

    private void cleanAll() {
        bookingSeatRepository.deleteAll();
        passengerRepository.deleteAll();
        bookingRepository.deleteAll();
        seatRepository.deleteAll();
        scheduleRepository.deleteAll();
        routeRepository.deleteAll();
        busRepository.deleteAll();
        operatorRepository.deleteAll();
        cityRepository.deleteAll();
    }

    @Test
    void expiresAbandonedDraftsInBoundedBatchesLeavesOtherStatusesUntouchedAndIsIdempotent() {
        // 3 expired drafts (oldest first): batchSize=2 should expire the oldest 2 first, then the 3rd.
        Booking expOldest = seedBooking(scheduleA, "RV-SWP-E1", BookingStatus.DRAFT,
                FIXED_NOW_UTC.minus(30, ChronoUnit.MINUTES), l1, SeatAllocationStatus.HELD);
        Booking expMiddle = seedBooking(scheduleB, "RV-SWP-E2", BookingStatus.DRAFT,
                FIXED_NOW_UTC.minus(10, ChronoUnit.MINUTES), l2, SeatAllocationStatus.HELD);
        Booking expBoundary = seedBooking(scheduleA, "RV-SWP-E3", BookingStatus.DRAFT,
                FIXED_NOW_UTC, l3, SeatAllocationStatus.HELD); // expiresAt == nowUtc -> MUST expire

        // Must NOT be touched by sweep:
        Booking activeDraft = seedBooking(scheduleA, "RV-SWP-ACT", BookingStatus.DRAFT,
                FIXED_NOW_UTC.plus(5, ChronoUnit.MINUTES), l4, SeatAllocationStatus.HELD);
        Booking confirmed = seedBooking(scheduleA, "RV-SWP-CNF", BookingStatus.CONFIRMED,
                FIXED_NOW_UTC.minus(60, ChronoUnit.MINUTES), l5, SeatAllocationStatus.CONFIRMED);
        Booking cancelled = seedBooking(scheduleA, "RV-SWP-CAN", BookingStatus.CANCELLED,
                FIXED_NOW_UTC.minus(60, ChronoUnit.MINUTES), l6, SeatAllocationStatus.RELEASED);

        // First sweep (batch-size=2): expires expOldest and expMiddle only.
        SweepResult firstRun = sweepService.sweepExpiredDrafts();
        assertThat(firstRun.candidatesFound()).isEqualTo(2);
        assertThat(firstRun.expiredBookings()).isEqualTo(2);
        assertThat(firstRun.expiredAllocations()).isEqualTo(2);

        assertStatus(expOldest, BookingStatus.EXPIRED, SeatAllocationStatus.EXPIRED);
        assertStatus(expMiddle, BookingStatus.EXPIRED, SeatAllocationStatus.EXPIRED);
        assertStatus(expBoundary, BookingStatus.DRAFT, SeatAllocationStatus.HELD);

        // Second sweep picks up boundary expired draft.
        SweepResult secondRun = sweepService.sweepExpiredDrafts();
        assertThat(secondRun.candidatesFound()).isEqualTo(1);
        assertThat(secondRun.expiredBookings()).isEqualTo(1);
        assertThat(secondRun.expiredAllocations()).isEqualTo(1);
        assertStatus(expBoundary, BookingStatus.EXPIRED, SeatAllocationStatus.EXPIRED);

        // Third sweep is completely idempotent (zero changes).
        SweepResult thirdRun = sweepService.sweepExpiredDrafts();
        assertThat(thirdRun).isEqualTo(new SweepResult(0, 0, 0, 0));

        // Active, confirmed, and cancelled bookings remain completely untouched.
        assertStatus(activeDraft, BookingStatus.DRAFT, SeatAllocationStatus.HELD);
        assertStatus(confirmed, BookingStatus.CONFIRMED, SeatAllocationStatus.CONFIRMED);
        assertStatus(cancelled, BookingStatus.CANCELLED, SeatAllocationStatus.RELEASED);

        // Re-holding a seat expired by the background sweep works seamlessly with BookingDraftService.
        CreateBookingDraftRequest rebook = new CreateBookingDraftRequest(
                scheduleA.getId(),
                "new.rider@example.com",
                "+919888877776",
                List.of(new PassengerSeatRequest(l1.getId(), "New Rider", 28, PassengerGender.FEMALE))
        );
        var created = bookingDraftService.createDraft(rebook);
        assertThat(created.response().status()).isEqualTo(BookingStatus.DRAFT);
        assertThat(created.response().seats()).hasSize(1);
    }

    @Test
    void respectsCustomBatchSizeAndNeverTouchesReleasedAllocationInsideExpiredDraft() {
        Booking draft = seedBooking(scheduleA, "RV-SWP-REL", BookingStatus.DRAFT,
                FIXED_NOW_UTC.minus(5, ChronoUnit.MINUTES), l1, SeatAllocationStatus.RELEASED);

        BookingExpirySweepService customBatch = new BookingExpirySweepService(
                bookingRepository,
                batchService,
                new BookingExpiryProperties(true, 60_000L, 0L, 10),
                Clock.fixed(FIXED_NOW_UTC, ZoneOffset.UTC)
        );
        SweepResult result = customBatch.sweepExpiredDrafts();
        assertThat(result.expiredBookings()).isEqualTo(1);
        assertThat(result.expiredAllocations()).isZero();
        assertStatus(draft, BookingStatus.EXPIRED, SeatAllocationStatus.RELEASED);
    }

    private void assertStatus(Booking booking, BookingStatus expectedBooking, SeatAllocationStatus expectedSeat) {
        assertThat(bookingRepository.findById(booking.getId()).orElseThrow().getStatus())
                .isEqualTo(expectedBooking);
        assertThat(bookingSeatRepository.findByBooking_Id(booking.getId()).get(0).getAllocationStatus())
                .isEqualTo(expectedSeat);
    }

    private Booking seedBooking(
            BusSchedule schedule,
            String displayCode,
            BookingStatus status,
            Instant expiresAtUtc,
            Seat seat,
            SeatAllocationStatus allocationStatus
    ) {
        String token = tokenService.generateAccessToken();
        Booking booking = bookingRepository.save(new Booking(
                displayCode, tokenService.sha256Hex(token), schedule, status,
                "sweep@example.com", "+919000000123", new BigDecimal("699.00"),
                expiresAtUtc.minus(15, ChronoUnit.MINUTES), expiresAtUtc, true
        ));
        BookingPassenger passenger = passengerRepository.save(
                new BookingPassenger(booking, "Sweep Rider", 30, PassengerGender.MALE)
        );
        bookingSeatRepository.save(new BookingSeat(
                booking, schedule, bus, seat, passenger, new BigDecimal("699.00"), allocationStatus
        ));
        return booking;
    }
}
