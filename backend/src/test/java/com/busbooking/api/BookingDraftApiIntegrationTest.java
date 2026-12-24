package com.busbooking.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.busbooking.BusBookingApplication;
import com.busbooking.controller.BookingController;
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
import com.busbooking.service.BookingTokenService;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@ActiveProfiles("test")
class BookingDraftApiIntegrationTest {

    static {
        // Mirror BusBookingApplication startup ordering so H2 committed DATE reads match UTC.
        BusBookingApplication.ensureUtcDefaultTimezone();
    }

    // 2027-01-05 19:00 UTC == 2027-01-06 00:30 IST
    private static final Instant FIXED_NOW_UTC = Instant.parse("2027-01-05T19:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedBookingDraftClock() {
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
    @Autowired private BookingTokenService tokenService;

    private MockMvc mockMvc;
    private City pnq;
    private City bom;
    private BusOperator op;
    private BusRoute route;
    private Bus busA;
    private Bus busB;
    private BusSchedule schedule;
    private Seat a1, a2, a3, a4, a5, a6, b1;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        cleanAll();

        pnq = cityRepository.save(new City("PNQ", "Pune", "Maharashtra", true));
        bom = cityRepository.save(new City("BOM", "Mumbai", "Maharashtra", true));
        op = operatorRepository.save(new BusOperator("OP_DRAFT_TEST", "Demo Coach", "Test", true));

        busA = busRepository.save(new Bus(op, "DRF-BUS-A", "Demo Sleeper", BusType.AC_SLEEPER, 6, "[\"AC\"]", true));
        busB = busRepository.save(new Bus(op, "DRF-BUS-B", "Other Bus", BusType.AC_SEATER, 1, "[\"AC\"]", true));

        a1 = seatRepository.save(new Seat(busA, "L1", SeatDeck.LOWER, SeatType.SLEEPER, 1, 1));
        a2 = seatRepository.save(new Seat(busA, "L2", SeatDeck.LOWER, SeatType.SLEEPER, 1, 2));
        a3 = seatRepository.save(new Seat(busA, "L3", SeatDeck.LOWER, SeatType.SLEEPER, 2, 1));
        a4 = seatRepository.save(new Seat(busA, "L4", SeatDeck.LOWER, SeatType.SLEEPER, 2, 2));
        a5 = seatRepository.save(new Seat(busA, "U1", SeatDeck.UPPER, SeatType.SLEEPER, 1, 1));
        a6 = seatRepository.save(new Seat(busA, "U2", SeatDeck.UPPER, SeatType.SLEEPER, 1, 2));
        b1 = seatRepository.save(new Seat(busB, "X1", SeatDeck.LOWER, SeatType.SEATER, 1, 1));

        route = routeRepository.save(new BusRoute(pnq, bom, 150, 210, true, true));
        schedule = scheduleRepository.save(new BusSchedule(
                route, busA, LocalDate.of(2027, 1, 10),
                Instant.parse("2027-01-10T01:30:00Z"),
                Instant.parse("2027-01-10T05:00:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));
    }

    @Test
    void createsDraftWith15MinuteHoldServerFareHashOnlyTokenAndUpdatesSeatMap() throws Exception {
        // Deliberately include forged totalAmountInr in JSON; server must ignore it.
        String payload = """
                {
                  "scheduleId": %d,
                  "contactEmail": "asha@example.com",
                  "contactPhone": "+919876543210",
                  "totalAmountInr": 1.00,
                  "passengers": [
                    { "seatId": %d, "fullName": "Asha Kulkarni", "age": 29, "gender": "FEMALE" },
                    { "seatId": %d, "fullName": "Rohan Kulkarni", "age": 32, "gender": "MALE" }
                  ]
                }
                """.formatted(schedule.getId(), a1.getId(), a2.getId());

        MvcResult result = mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(header().exists(BookingController.BOOKING_TOKEN_HEADER))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status", is("DRAFT")))
                .andExpect(jsonPath("$.dataMode", is("SAMPLE")))
                .andExpect(jsonPath("$.isSample", is(true)))
                .andExpect(jsonPath("$.scheduleId", is(schedule.getId().intValue())))
                .andExpect(jsonPath("$.serviceDate", is("2027-01-10")))
                .andExpect(jsonPath("$.displayTimezone", is("Asia/Kolkata")))
                .andExpect(jsonPath("$.totalAmountInr", is(1398.00)))
                .andExpect(jsonPath("$.createdAtUtc", is(FIXED_NOW_UTC.toString())))
                .andExpect(jsonPath("$.expiresAtUtc", is(FIXED_NOW_UTC.plus(15, ChronoUnit.MINUTES).toString())))
                .andExpect(jsonPath("$.holdDurationSeconds", is(900)))
                .andExpect(jsonPath("$.confirmationRequired", is(true)))
                .andExpect(jsonPath("$.seats", hasSize(2)))
                .andExpect(jsonPath("$.seats[*].seatCode", contains("L1", "L2")))
                // Verify sensitive/internal fields are NOT returned in body
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.accessTokenHash").doesNotExist())
                .andExpect(jsonPath("$.contactEmail").doesNotExist())
                .andExpect(jsonPath("$.contactPhone").doesNotExist())
                .andReturn();

        String plaintextToken = result.getResponse().getHeader(BookingController.BOOKING_TOKEN_HEADER);
        assertThat(plaintextToken).hasSize(43).matches("^[A-Za-z0-9_-]{43}$");

        // Database stores SHA-256 hash only, never plaintext
        String expectedHash = tokenService.sha256Hex(plaintextToken);
        Booking saved = bookingRepository.findByAccessTokenHash(expectedHash).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(BookingStatus.DRAFT);
        assertThat(saved.getAccessTokenHash()).isEqualTo(expectedHash).isNotEqualTo(plaintextToken);
        assertThat(saved.getTotalAmountInr()).isEqualByComparingTo("1398.00");
        assertThat(saved.getExpiresAtUtc()).isEqualTo(FIXED_NOW_UTC.plus(15, ChronoUnit.MINUTES));
        assertThat(passengerRepository.findByBooking_Id(saved.getId())).hasSize(2);
        assertThat(bookingSeatRepository.findByBooking_Id(saved.getId()))
                .hasSize(2)
                .allSatisfy(bs -> assertThat(bs.getAllocationStatus()).isEqualTo(SeatAllocationStatus.HELD));

        // Seat map reflects newly HELD seats and reconciled counts
        mockMvc.perform(get("/api/v1/schedules/{id}/seats", schedule.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSeats", is(6)))
                .andExpect(jsonPath("$.availableSeats", is(4)))
                .andExpect(jsonPath("$.heldSeats", is(2)))
                .andExpect(jsonPath("$.bookedSeats", is(0)))
                .andExpect(jsonPath("$.seats[*].seatCode", contains("L1", "L2", "L3", "L4", "U1", "U2")))
                .andExpect(jsonPath("$.seats[*].status",
                        contains("HELD", "HELD", "AVAILABLE", "AVAILABLE", "AVAILABLE", "AVAILABLE")));
    }

    @Test
    void reconcilesExpiredAndCancelledStaleHoldsWhilePreservingConfirmedAllocations() throws Exception {
        // 1. Expired DRAFT at exact boundary (expiresAtUtc == FIXED_NOW_UTC) holding L1
        Booking expiredDraft = bookingRepository.save(new Booking(
                "RV-OLD-EXP", "e".repeat(64), schedule, BookingStatus.DRAFT,
                "exp@example.com", "+910000000001", new BigDecimal("699.00"),
                FIXED_NOW_UTC.minus(15, ChronoUnit.MINUTES), FIXED_NOW_UTC, true
        ));
        BookingPassenger pExp = passengerRepository.save(
                new BookingPassenger(expiredDraft, "Expired User", 28, PassengerGender.OTHER));
        BookingSeat bsExp = bookingSeatRepository.save(
                new BookingSeat(expiredDraft, schedule, busA, a1, pExp, new BigDecimal("699.00"), SeatAllocationStatus.HELD));

        // 2. CANCELLED booking with stale HELD row on L2
        Booking cancelled = bookingRepository.save(new Booking(
                "RV-OLD-CAN", "c".repeat(64), schedule, BookingStatus.CANCELLED,
                "can@example.com", "+910000000002", new BigDecimal("699.00"),
                FIXED_NOW_UTC.minus(10, ChronoUnit.MINUTES), FIXED_NOW_UTC.plus(5, ChronoUnit.MINUTES), true
        ));
        BookingPassenger pCan = passengerRepository.save(
                new BookingPassenger(cancelled, "Cancelled User", 30, PassengerGender.MALE));
        BookingSeat bsCan = bookingSeatRepository.save(
                new BookingSeat(cancelled, schedule, busA, a2, pCan, new BigDecimal("699.00"), SeatAllocationStatus.HELD));

        // 3. CONFIRMED booking (even with past expiry) holding L3 -> must stay untouched!
        Booking confirmed = bookingRepository.save(new Booking(
                "RV-OLD-CNF", "f".repeat(64), schedule, BookingStatus.CONFIRMED,
                "cnf@example.com", "+910000000003", new BigDecimal("699.00"),
                FIXED_NOW_UTC.minus(2, ChronoUnit.HOURS), FIXED_NOW_UTC.minus(1, ChronoUnit.HOURS), true
        ));
        BookingPassenger pCnf = passengerRepository.save(
                new BookingPassenger(confirmed, "Confirmed User", 35, PassengerGender.FEMALE));
        BookingSeat bsCnf = bookingSeatRepository.save(
                new BookingSeat(confirmed, schedule, busA, a3, pCnf, new BigDecimal("699.00"), SeatAllocationStatus.CONFIRMED));

        // 4. CANCELLED booking with stale CONFIRMED allocation on L4 -> must be released
        BookingPassenger pCanConf = passengerRepository.save(
                new BookingPassenger(cancelled, "Cancelled Conf User", 31, PassengerGender.FEMALE));
        BookingSeat bsCanConf = bookingSeatRepository.save(
                new BookingSeat(cancelled, schedule, busA, a4, pCanConf, new BigDecimal("699.00"), SeatAllocationStatus.CONFIRMED));

        // 5. EXPIRED booking with stale CONFIRMED allocation on U1 -> must be expired
        Booking alreadyExpired = bookingRepository.save(new Booking(
                "RV-OLD-EX2", "d".repeat(64), schedule, BookingStatus.EXPIRED,
                "ex2@example.com", "+910000000004", new BigDecimal("699.00"),
                FIXED_NOW_UTC.minus(40, ChronoUnit.MINUTES), FIXED_NOW_UTC.minus(25, ChronoUnit.MINUTES), true
        ));
        BookingPassenger pEx2 = passengerRepository.save(
                new BookingPassenger(alreadyExpired, "Expired Conf User", 33, PassengerGender.OTHER));
        BookingSeat bsEx2Conf = bookingSeatRepository.save(
                new BookingSeat(alreadyExpired, schedule, busA, a5, pEx2, new BigDecimal("699.00"), SeatAllocationStatus.CONFIRMED));

        // Seat map must consider L1, L2, L4, U1 AVAILABLE and L3 BOOKED before new booking
        mockMvc.perform(get("/api/v1/schedules/{id}/seats", schedule.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableSeats", is(5)))
                .andExpect(jsonPath("$.heldSeats", is(0)))
                .andExpect(jsonPath("$.bookedSeats", is(1)));

        // Create new draft reusing L1, L2, L4, U1 -> succeeds after reconciliation
        String reusePayload = """
                {
                  "scheduleId": %d,
                  "contactEmail": "new@example.com",
                  "contactPhone": "+919111111111",
                  "passengers": [
                    { "seatId": %d, "fullName": "New One", "age": 25, "gender": "MALE" },
                    { "seatId": %d, "fullName": "New Two", "age": 27, "gender": "FEMALE" },
                    { "seatId": %d, "fullName": "New Three", "age": 29, "gender": "MALE" },
                    { "seatId": %d, "fullName": "New Four", "age": 30, "gender": "FEMALE" }
                  ]
                }
                """.formatted(schedule.getId(), a1.getId(), a2.getId(), a4.getId(), a5.getId());

        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reusePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seats[*].seatCode", contains("L1", "L2", "L4", "U1")));

        // Verify stale rows transitioned correctly and CONFIRMED row stayed untouched
        assertThat(bookingRepository.findById(expiredDraft.getId()).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.EXPIRED);
        assertThat(bookingSeatRepository.findById(bsExp.getId()).orElseThrow().getAllocationStatus())
                .isEqualTo(SeatAllocationStatus.EXPIRED);
        assertThat(bookingSeatRepository.findById(bsCan.getId()).orElseThrow().getAllocationStatus())
                .isEqualTo(SeatAllocationStatus.RELEASED);
        assertThat(bookingSeatRepository.findById(bsCanConf.getId()).orElseThrow().getAllocationStatus())
                .isEqualTo(SeatAllocationStatus.RELEASED);
        assertThat(bookingSeatRepository.findById(bsEx2Conf.getId()).orElseThrow().getAllocationStatus())
                .isEqualTo(SeatAllocationStatus.EXPIRED);
        assertThat(bookingRepository.findById(confirmed.getId()).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.CONFIRMED);
        assertThat(bookingSeatRepository.findById(bsCnf.getId()).orElseThrow().getAllocationStatus())
                .isEqualTo(SeatAllocationStatus.CONFIRMED);

        // Attempting to hold CONFIRMED seat L3 must return 409 SEAT_ALREADY_UNAVAILABLE
        String confirmedConflict = singleSeatPayload(schedule.getId(), a3.getId());
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(confirmedConflict))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.code", is("SEAT_ALREADY_UNAVAILABLE")));

        // Attempting to hold newly held seat L1 again must return 409 SEAT_ALREADY_UNAVAILABLE
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(singleSeatPayload(schedule.getId(), a1.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("SEAT_ALREADY_UNAVAILABLE")));
    }

    @Test
    void rejectsDuplicateSeatsOtherBusSeatsInvalidSchedulesAndBadPassengerInput() throws Exception {
        // Duplicate seat in same request -> 400 DUPLICATE_SEAT_SELECTION
        String dupPayload = """
                {
                  "scheduleId": %d,
                  "contactEmail": "dup@example.com",
                  "contactPhone": "+919000000000",
                  "passengers": [
                    { "seatId": %d, "fullName": "One", "age": 25, "gender": "MALE" },
                    { "seatId": %d, "fullName": "Two", "age": 26, "gender": "FEMALE" }
                  ]
                }
                """.formatted(schedule.getId(), a1.getId(), a1.getId());
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dupPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("DUPLICATE_SEAT_SELECTION")));

        // Seat belonging to another bus -> 400 INVALID_SEAT_SELECTION
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(singleSeatPayload(schedule.getId(), b1.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_SEAT_SELECTION")));

        // Non-existent schedule -> 404
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(singleSeatPayload(999999L, a1.getId())))
                .andExpect(status().isNotFound());

        // Cancelled schedule -> 409 SCHEDULE_NOT_BOOKABLE
        BusSchedule cancelledSched = scheduleRepository.save(new BusSchedule(
                route, busA, LocalDate.of(2027, 1, 11),
                Instant.parse("2027-01-11T01:30:00Z"),
                Instant.parse("2027-01-11T05:00:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.CANCELLED, true
        ));
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(singleSeatPayload(cancelledSched.getId(), a1.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("SCHEDULE_NOT_BOOKABLE")));

        // Departed schedule -> 409 SCHEDULE_DEPARTED
        BusSchedule pastSched = scheduleRepository.save(new BusSchedule(
                route, busA, LocalDate.of(2027, 1, 5),
                FIXED_NOW_UTC.minus(1, ChronoUnit.HOURS),
                FIXED_NOW_UTC.plus(2, ChronoUnit.HOURS),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(singleSeatPayload(pastSched.getId(), a1.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("SCHEDULE_DEPARTED")));

        // Incomplete seat layout -> 409 SEAT_LAYOUT_NOT_CONFIGURED
        Bus emptyBus = busRepository.save(new Bus(op, "DRF-EMPTY", "Empty", BusType.AC_SEATER, 10, "[]", true));
        BusSchedule emptySched = scheduleRepository.save(new BusSchedule(
                route, emptyBus, LocalDate.of(2027, 1, 12),
                Instant.parse("2027-01-12T01:30:00Z"),
                Instant.parse("2027-01-12T05:00:00Z"),
                new BigDecimal("500.00"), ScheduleStatus.SCHEDULED, true
        ));
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(singleSeatPayload(emptySched.getId(), a1.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("SEAT_LAYOUT_NOT_CONFIGURED")));

        // Empty passenger list & invalid email/age -> 400
        String badBody = """
                {
                  "scheduleId": %d,
                  "contactEmail": "not-an-email",
                  "contactPhone": "+919000000000",
                  "passengers": []
                }
                """.formatted(schedule.getId());
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badBody))
                .andExpect(status().isBadRequest());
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

    private String singleSeatPayload(Long scheduleId, Long seatId) {
        return """
                {
                  "scheduleId": %d,
                  "contactEmail": "test@example.com",
                  "contactPhone": "+919000000000",
                  "passengers": [
                    { "seatId": %d, "fullName": "Traveler", "age": 30, "gender": "PREFER_NOT_TO_SAY" }
                  ]
                }
                """.formatted(scheduleId, seatId);
    }
}
