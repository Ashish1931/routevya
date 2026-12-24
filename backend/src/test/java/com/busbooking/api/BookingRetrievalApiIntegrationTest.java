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
class BookingRetrievalApiIntegrationTest {

    static {
        BusBookingApplication.ensureUtcDefaultTimezone();
    }

    // 2027-01-05 19:00 UTC == 2027-01-06 00:30 IST
    private static final Instant FIXED_NOW_UTC = Instant.parse("2027-01-05T19:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedRetrievalClock() {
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
    private Bus bus;
    private BusSchedule schedule;
    private Seat l1, l2, l3, l4;

    @BeforeEach
    void setUp() {
        cleanAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();

        City pnq = cityRepository.save(new City("PNQ", "Pune", "Maharashtra", true));
        City bom = cityRepository.save(new City("BOM", "Mumbai", "Maharashtra", true));
        BusOperator op = operatorRepository.save(new BusOperator("OP_RET", "Demo Coach", "Test", true));
        bus = busRepository.save(new Bus(op, "RET-BUS-1", "Sleeper", BusType.AC_SLEEPER, 4, "[]", true));
        l1 = seatRepository.save(new Seat(bus, "L1", SeatDeck.LOWER, SeatType.SLEEPER, 1, 1));
        l2 = seatRepository.save(new Seat(bus, "L2", SeatDeck.LOWER, SeatType.SLEEPER, 1, 2));
        l3 = seatRepository.save(new Seat(bus, "L3", SeatDeck.LOWER, SeatType.SLEEPER, 2, 1));
        l4 = seatRepository.save(new Seat(bus, "L4", SeatDeck.LOWER, SeatType.SLEEPER, 2, 2));
        BusRoute route = routeRepository.save(new BusRoute(pnq, bom, 150, 210, true, true));
        schedule = scheduleRepository.save(new BusSchedule(
                route, bus, LocalDate.of(2027, 1, 10),
                Instant.parse("2027-01-10T01:30:00Z"),
                Instant.parse("2027-01-10T05:00:00Z"),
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
    void retrievesActiveDraftWithMaskedPiiNoInternalIdsNoTokenAndNoStore() throws Exception {
        String createPayloadA = """
                {
                  "scheduleId": %d,
                  "contactEmail": "asha.kulkarni@example.com",
                  "contactPhone": "+919876543210",
                  "passengers": [
                    { "seatId": %d, "fullName": "Asha Kulkarni", "age": 29, "gender": "FEMALE" },
                    { "seatId": %d, "fullName": "Rohan Kulkarni", "age": 32, "gender": "MALE" }
                  ]
                }
                """.formatted(schedule.getId(), l1.getId(), l2.getId());
        String createPayloadB = """
                {
                  "scheduleId": %d,
                  "contactEmail": "other@example.com",
                  "contactPhone": "+919111112222",
                  "passengers": [
                    { "seatId": %d, "fullName": "Other Rider", "age": 40, "gender": "OTHER" }
                  ]
                }
                """.formatted(schedule.getId(), l3.getId());

        String tokenA = mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayloadA))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(BookingController.BOOKING_TOKEN_HEADER);
        String tokenB = mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayloadB))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(BookingController.BOOKING_TOKEN_HEADER);

        String hashA = tokenService.sha256Hex(tokenA);

        MvcResult resultA = mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, tokenA))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist(BookingController.BOOKING_TOKEN_HEADER))
                .andExpect(jsonPath("$.status", is("DRAFT")))
                .andExpect(jsonPath("$.dataMode", is("SAMPLE")))
                .andExpect(jsonPath("$.isSample", is(true)))
                .andExpect(jsonPath("$.serviceDate", is("2027-01-10")))
                .andExpect(jsonPath("$.displayTimezone", is("Asia/Kolkata")))
                .andExpect(jsonPath("$.createdAtUtc", is(FIXED_NOW_UTC.toString())))
                .andExpect(jsonPath("$.expiresAtUtc", is(FIXED_NOW_UTC.plus(15, ChronoUnit.MINUTES).toString())))
                .andExpect(jsonPath("$.holdDurationSeconds", is(900)))
                .andExpect(jsonPath("$.totalAmountInr", is(1398.00)))
                .andExpect(jsonPath("$.contactEmailMasked", is("a***@example.com")))
                .andExpect(jsonPath("$.contactPhoneMasked", is("******3210")))
                .andExpect(jsonPath("$.confirmationRequired", is(true)))
                .andExpect(jsonPath("$.seats", hasSize(2)))
                .andExpect(jsonPath("$.seats[*].seatCode", contains("L1", "L2")))
                .andExpect(jsonPath("$.seats[*].allocationStatus", contains("HELD", "HELD")))
                .andExpect(jsonPath("$.seats[*].passengerName", contains("Asha Kulkarni", "Rohan Kulkarni")))
                // Zero internal DB IDs, raw PII, token, or token hash
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.bookingId").doesNotExist())
                .andExpect(jsonPath("$.scheduleId").doesNotExist())
                .andExpect(jsonPath("$.contactEmail").doesNotExist())
                .andExpect(jsonPath("$.contactPhone").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.accessTokenHash").doesNotExist())
                .andExpect(jsonPath("$.seats[0].seatId").doesNotExist())
                .andExpect(jsonPath("$.seats[0].passengerId").doesNotExist())
                .andReturn();

        String bodyA = resultA.getResponse().getContentAsString();
        assertThat(bodyA).doesNotContain(tokenA, hashA, "asha.kulkarni@example.com", "9876543210", "Other Rider");

        // Token B strictly retrieves booking B only
        mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactEmailMasked", is("o***@example.com")))
                .andExpect(jsonPath("$.contactPhoneMasked", is("******2222")))
                .andExpect(jsonPath("$.seats", hasSize(1)))
                .andExpect(jsonPath("$.seats[0].seatCode", is("L3")));
    }

    @Test
    void rejectsMissingBlankMalformedAndUnknownTokensSafelyWithNoStore() throws Exception {
        mockMvc.perform(get("/api/v1/bookings/current"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.code", is("MISSING_BOOKING_TOKEN")));

        mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, "   "))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code", is("MISSING_BOOKING_TOKEN")));

        String malformed = "bad-token-123";
        MvcResult badFmt = mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, malformed))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status", is(404)))
                .andExpect(jsonPath("$.code", is("BOOKING_NOT_FOUND")))
                .andExpect(jsonPath("$.message", is("Booking not found.")))
                .andReturn();
        assertThat(badFmt.getResponse().getContentAsString()).doesNotContain(malformed);

        String unknownToken = tokenService.generateAccessToken();
        MvcResult unknownRes = mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, unknownToken))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status", is(404)))
                .andExpect(jsonPath("$.code", is("BOOKING_NOT_FOUND")))
                .andExpect(jsonPath("$.message", is("Booking not found.")))
                .andReturn();
        assertThat(unknownRes.getResponse().getContentAsString()).doesNotContain(unknownToken);
    }

    @Test
    void handlesExpiredCancelledAndConfirmedStatusesReadOnlyWithNoStoreAndNoPii() throws Exception {
        String expBoundaryToken = tokenService.generateAccessToken();
        Booking expBoundary = seedBooking(expBoundaryToken, "RV-RET-EXP1", BookingStatus.DRAFT,
                FIXED_NOW_UTC.minus(15, ChronoUnit.MINUTES), FIXED_NOW_UTC, l1, SeatAllocationStatus.HELD);

        String alreadyExpToken = tokenService.generateAccessToken();
        seedBooking(alreadyExpToken, "RV-RET-EXP2", BookingStatus.EXPIRED,
                FIXED_NOW_UTC.minus(30, ChronoUnit.MINUTES), FIXED_NOW_UTC.minus(15, ChronoUnit.MINUTES), l2, SeatAllocationStatus.EXPIRED);

        String cancelledToken = tokenService.generateAccessToken();
        seedBooking(cancelledToken, "RV-RET-CANC", BookingStatus.CANCELLED,
                FIXED_NOW_UTC.minus(10, ChronoUnit.MINUTES), FIXED_NOW_UTC.plus(5, ChronoUnit.MINUTES), l3, SeatAllocationStatus.RELEASED);

        String confirmedToken = tokenService.generateAccessToken();
        seedBooking(confirmedToken, "RV-RET-CONF", BookingStatus.CONFIRMED,
                FIXED_NOW_UTC.minus(2, ChronoUnit.HOURS), FIXED_NOW_UTC.minus(1, ChronoUnit.HOURS), l4, SeatAllocationStatus.CONFIRMED);

        // Boundary DRAFT (expiresAtUtc == FIXED_NOW_UTC) -> 410 BOOKING_DRAFT_EXPIRED, zero PII, NO DB mutation
        MvcResult expBoundaryRes = mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, expBoundaryToken))
                .andExpect(status().isGone())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status", is(410)))
                .andExpect(jsonPath("$.code", is("BOOKING_DRAFT_EXPIRED")))
                .andReturn();
        assertThat(expBoundaryRes.getResponse().getContentAsString()).doesNotContain("Secret Name", "secret@example.com");

        // Verify GET did NOT mutate database rows
        assertThat(bookingRepository.findById(expBoundary.getId()).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.DRAFT);
        assertThat(bookingSeatRepository.findByBooking_Id(expBoundary.getId()).get(0).getAllocationStatus())
                .isEqualTo(SeatAllocationStatus.HELD);

        // Already EXPIRED -> 410 BOOKING_DRAFT_EXPIRED
        mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, alreadyExpToken))
                .andExpect(status().isGone())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code", is("BOOKING_DRAFT_EXPIRED")));

        // CANCELLED -> 409 BOOKING_CANCELLED
        mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, cancelledToken))
                .andExpect(status().isConflict())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.code", is("BOOKING_CANCELLED")));

        // CONFIRMED -> 409 BOOKING_NOT_DRAFT
        mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, confirmedToken))
                .andExpect(status().isConflict())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.code", is("BOOKING_NOT_DRAFT")));
    }

    private Booking seedBooking(
            String plaintextToken,
            String displayCode,
            BookingStatus status,
            Instant createdAt,
            Instant expiresAt,
            Seat seat,
            SeatAllocationStatus allocationStatus
    ) {
        Booking booking = bookingRepository.save(new Booking(
                displayCode, tokenService.sha256Hex(plaintextToken), schedule, status,
                "secret@example.com", "+919999888877", new BigDecimal("699.00"),
                createdAt, expiresAt, true
        ));
        BookingPassenger passenger = passengerRepository.save(
                new BookingPassenger(booking, "Secret Name", 30, PassengerGender.PREFER_NOT_TO_SAY)
        );
        bookingSeatRepository.save(new BookingSeat(
                booking, schedule, bus, seat, passenger, new BigDecimal("699.00"), allocationStatus
        ));
        return booking;
    }
}
