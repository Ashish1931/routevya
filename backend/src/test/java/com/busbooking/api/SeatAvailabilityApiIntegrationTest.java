package com.busbooking.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SeatAvailabilityApiIntegrationTest {

    // 2027-01-05 19:00 UTC == 2027-01-06 00:30 IST
    private static final Instant FIXED_NOW_UTC = Instant.parse("2027-01-05T19:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedSeatTestClock() {
            return Clock.fixed(FIXED_NOW_UTC, ZoneOffset.UTC);
        }
    }

    @Autowired private WebApplicationContext context;
    @Autowired private CityRepository cityRepository;
    @Autowired private BusOperatorRepository operatorRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private BusRouteRepository routeRepository;
    @Autowired private BusScheduleRepository scheduleRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingPassengerRepository passengerRepository;
    @Autowired private BookingSeatRepository bookingSeatRepository;

    private MockMvc mockMvc;
    private BusRoute route;
    private Bus busA;
    private Bus busB;
    private BusSchedule scheduleA;
    private Seat a1, a2, a3, a4, a5, a6;
    private Seat b1;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();

        bookingSeatRepository.deleteAll();
        passengerRepository.deleteAll();
        bookingRepository.deleteAll();
        seatRepository.deleteAll();
        scheduleRepository.deleteAll();
        routeRepository.deleteAll();
        busRepository.deleteAll();
        operatorRepository.deleteAll();
        cityRepository.deleteAll();

        City pnq = cityRepository.save(new City("PNQ", "Pune", "Maharashtra", true));
        City bom = cityRepository.save(new City("BOM", "Mumbai", "Maharashtra", true));
        BusOperator op = operatorRepository.save(new BusOperator("OP_SEAT_TEST", "Demo Coach", "Test", true));

        busA = busRepository.save(new Bus(op, "SEAT-BUS-A", "Demo Sleeper", BusType.AC_SLEEPER, 6, "[\"AC\"]", true));
        busB = busRepository.save(new Bus(op, "SEAT-BUS-B", "Other Bus", BusType.AC_SEATER, 1, "[\"AC\"]", true));

        a1 = seatRepository.save(new Seat(busA, "L1", SeatDeck.LOWER, SeatType.SLEEPER, 1, 1));
        a2 = seatRepository.save(new Seat(busA, "L2", SeatDeck.LOWER, SeatType.SLEEPER, 1, 2));
        a3 = seatRepository.save(new Seat(busA, "L3", SeatDeck.LOWER, SeatType.SLEEPER, 2, 1));
        a4 = seatRepository.save(new Seat(busA, "L4", SeatDeck.LOWER, SeatType.SLEEPER, 2, 2));
        a5 = seatRepository.save(new Seat(busA, "U1", SeatDeck.UPPER, SeatType.SLEEPER, 1, 1));
        a6 = seatRepository.save(new Seat(busA, "U2", SeatDeck.UPPER, SeatType.SLEEPER, 1, 2));
        b1 = seatRepository.save(new Seat(busB, "X1", SeatDeck.LOWER, SeatType.SEATER, 1, 1));

        route = routeRepository.save(new BusRoute(pnq, bom, 150, 210, true, true));
        scheduleA = scheduleRepository.save(new BusSchedule(
                route, busA, LocalDate.of(2027, 1, 10),
                Instant.parse("2027-01-10T01:30:00Z"),
                Instant.parse("2027-01-10T05:00:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));
    }

    @Test
    void returnsAllSeatsAvailableWhenNoAllocationsExistAndNoPiiLeaks() throws Exception {
        mockMvc.perform(get("/api/v1/schedules/{id}/seats", scheduleA.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId", is(scheduleA.getId().intValue())))
                .andExpect(jsonPath("$.scheduleStatus", is("SCHEDULED")))
                .andExpect(jsonPath("$.serviceDate", is("2027-01-10")))
                .andExpect(jsonPath("$.timezone", is("Asia/Kolkata")))
                .andExpect(jsonPath("$.snapshotAtUtc", is(FIXED_NOW_UTC.toString())))
                .andExpect(jsonPath("$.busId", is(busA.getId().intValue())))
                .andExpect(jsonPath("$.busModel", is("Demo Sleeper")))
                .andExpect(jsonPath("$.busType", is("AC_SLEEPER")))
                .andExpect(jsonPath("$.operatorName", is("Demo Coach")))
                .andExpect(jsonPath("$.baseFareInr", is(699.00)))
                .andExpect(jsonPath("$.isSample", is(true)))
                .andExpect(jsonPath("$.totalSeats", is(6)))
                .andExpect(jsonPath("$.availableSeats", is(6)))
                .andExpect(jsonPath("$.heldSeats", is(0)))
                .andExpect(jsonPath("$.bookedSeats", is(0)))
                .andExpect(jsonPath("$.seats", hasSize(6)))
                .andExpect(jsonPath("$.seats[*].seatCode", contains("L1", "L2", "L3", "L4", "U1", "U2")))
                .andExpect(jsonPath("$.seats[*].status",
                        contains("AVAILABLE", "AVAILABLE", "AVAILABLE", "AVAILABLE", "AVAILABLE", "AVAILABLE")))
                // Verify zero booking/passenger PII fields leak
                .andExpect(jsonPath("$.seats[0].passengerName").doesNotExist())
                .andExpect(jsonPath("$.seats[0].bookingId").doesNotExist())
                .andExpect(jsonPath("$.contactEmail").doesNotExist())
                .andExpect(jsonPath("$.accessTokenHash").doesNotExist());
    }

    @Test
    void evaluatesHeldBookedExpiredReleasedCancelledAndExcludesOtherBusSeats() throws Exception {
        // 1. Active DRAFT + HELD (expires in future) -> L1 = HELD
        Booking activeDraft = createBooking("RV-T-1", "1".repeat(64), BookingStatus.DRAFT,
                FIXED_NOW_UTC.minus(5, ChronoUnit.MINUTES), FIXED_NOW_UTC.plus(10, ChronoUnit.MINUTES));
        allocate(activeDraft, busA, a1, SeatAllocationStatus.HELD);

        // 2. CONFIRMED booking with expiry in past -> L2 = BOOKED (confirmed never expires)
        Booking confirmed = createBooking("RV-T-2", "2".repeat(64), BookingStatus.CONFIRMED,
                FIXED_NOW_UTC.minus(2, ChronoUnit.HOURS), FIXED_NOW_UTC.minus(1, ChronoUnit.HOURS));
        allocate(confirmed, busA, a2, SeatAllocationStatus.CONFIRMED);

        // 3. DRAFT + HELD where expiresAtUtc == nowUtc (boundary) -> L3 = AVAILABLE (expired hold)
        Booking expiringNow = createBooking("RV-T-3", "3".repeat(64), BookingStatus.DRAFT,
                FIXED_NOW_UTC.minus(15, ChronoUnit.MINUTES), FIXED_NOW_UTC);
        allocate(expiringNow, busA, a3, SeatAllocationStatus.HELD);

        // 4. DRAFT + RELEASED and EXPIRED allocation rows -> L4 = AVAILABLE
        allocate(activeDraft, busA, a4, SeatAllocationStatus.RELEASED);
        allocate(activeDraft, busA, a4, SeatAllocationStatus.EXPIRED);

        // 5. CANCELLED booking with stale HELD row -> U1 = AVAILABLE
        Booking cancelled = createBooking("RV-T-4", "4".repeat(64), BookingStatus.CANCELLED,
                FIXED_NOW_UTC.minus(10, ChronoUnit.MINUTES), FIXED_NOW_UTC.plus(20, ChronoUnit.MINUTES));
        allocate(cancelled, busA, a5, SeatAllocationStatus.HELD);

        // 6. EXPIRED booking with stale HELD row -> U2 = AVAILABLE
        Booking expired = createBooking("RV-T-5", "5".repeat(64), BookingStatus.EXPIRED,
                FIXED_NOW_UTC.minus(30, ChronoUnit.MINUTES), FIXED_NOW_UTC.plus(10, ChronoUnit.MINUTES));
        allocate(expired, busA, a6, SeatAllocationStatus.HELD);

        // 7. Allocation tied to another bus (must never appear in busA's seat map)
        allocate(activeDraft, busB, b1, SeatAllocationStatus.HELD);

        mockMvc.perform(get("/api/v1/schedules/{id}/seats", scheduleA.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSeats", is(6)))
                .andExpect(jsonPath("$.availableSeats", is(4)))
                .andExpect(jsonPath("$.heldSeats", is(1)))
                .andExpect(jsonPath("$.bookedSeats", is(1)))
                .andExpect(jsonPath("$.seats", hasSize(6)))
                .andExpect(jsonPath("$.seats[*].seatCode", contains("L1", "L2", "L3", "L4", "U1", "U2")))
                .andExpect(jsonPath("$.seats[*].status",
                        contains("HELD", "BOOKED", "AVAILABLE", "AVAILABLE", "AVAILABLE", "AVAILABLE")));
    }

    @Test
    void handlesUnknownScheduleInvalidIdsAndBusWithoutSeatRowsSafely() throws Exception {
        mockMvc.perform(get("/api/v1/schedules/{id}/seats", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)));

        mockMvc.perform(get("/api/v1/schedules/0/seats"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)));

        mockMvc.perform(get("/api/v1/schedules/-5/seats"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)));

        mockMvc.perform(get("/api/v1/schedules/abc/seats"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)));

        // Bus with declared capacity 10 and zero physical seat rows -> 409 SEAT_LAYOUT_NOT_CONFIGURED
        BusOperator op = operatorRepository.findByCode("OP_SEAT_TEST").orElseThrow();
        Bus emptyBus = busRepository.save(new Bus(op, "SEAT-BUS-EMPTY", "Unconfigured", BusType.NON_AC_SEATER, 10, "[]", true));
        BusSchedule emptySchedule = scheduleRepository.save(new BusSchedule(
                route, emptyBus, LocalDate.of(2027, 1, 11),
                Instant.parse("2027-01-11T01:30:00Z"),
                Instant.parse("2027-01-11T05:00:00Z"),
                new BigDecimal("400.00"), ScheduleStatus.SCHEDULED, true
        ));

        mockMvc.perform(get("/api/v1/schedules/{id}/seats", emptySchedule.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.code", is("SEAT_LAYOUT_NOT_CONFIGURED")));

        // Bus with declared capacity 10 but only 8 physical seat rows -> 409 SEAT_LAYOUT_NOT_CONFIGURED
        Bus partialBus = busRepository.save(new Bus(op, "SEAT-BUS-PARTIAL", "Partial", BusType.NON_AC_SEATER, 10, "[]", true));
        for (int i = 1; i <= 8; i++) {
            seatRepository.save(new Seat(partialBus, "S" + i, SeatDeck.LOWER, SeatType.SEATER, i, 1));
        }
        BusSchedule partialSchedule = scheduleRepository.save(new BusSchedule(
                route, partialBus, LocalDate.of(2027, 1, 12),
                Instant.parse("2027-01-12T01:30:00Z"),
                Instant.parse("2027-01-12T05:00:00Z"),
                new BigDecimal("400.00"), ScheduleStatus.SCHEDULED, true
        ));

        mockMvc.perform(get("/api/v1/schedules/{id}/seats", partialSchedule.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.code", is("SEAT_LAYOUT_NOT_CONFIGURED")));
    }

    private Booking createBooking(
            String displayCode,
            String tokenHash,
            BookingStatus status,
            Instant createdAt,
            Instant expiresAt
    ) {
        return bookingRepository.save(new Booking(
                displayCode, tokenHash, scheduleA, status,
                "secret@example.com", "+919999999999", new BigDecimal("699.00"), createdAt, expiresAt, true
        ));
    }

    private void allocate(Booking booking, Bus bus, Seat seat, SeatAllocationStatus status) {
        BookingPassenger passenger = passengerRepository.save(
                new BookingPassenger(booking, "Private Passenger", 30, PassengerGender.PREFER_NOT_TO_SAY)
        );
        bookingSeatRepository.save(new BookingSeat(
                booking, scheduleA, bus, seat, passenger, new BigDecimal("699.00"), status
        ));
    }
}
