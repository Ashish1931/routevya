package com.busbooking.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.busbooking.controller.BookingController;
import com.busbooking.entity.Booking;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusOperator;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.City;
import com.busbooking.entity.Seat;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.ScheduleStatus;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * End-to-end H2 test (NO outer test @Transactional) proving REQUIRES_NEW retries
 * real database unique-constraint collisions cleanly and leaves zero partial rows.
 */
@SpringBootTest
@ActiveProfiles("test")
class BookingDraftCollisionApiIntegrationTest {

    private static final Instant FIXED_NOW_UTC = Instant.parse("2027-01-05T19:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedCollisionClock() {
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
    @MockitoSpyBean private BookingTokenService tokenService;

    private MockMvc mockMvc;
    private BusSchedule schedule;
    private Seat seatL1;
    private String existingDisplayCode = "RV-D-DUP001";
    private String existingToken = "existing-token-0000000000000000000000000001";

    @BeforeEach
    void setUp() {
        cleanAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();

        City pnq = cityRepository.save(new City("PNQ", "Pune", "Maharashtra", true));
        City bom = cityRepository.save(new City("BOM", "Mumbai", "Maharashtra", true));
        BusOperator op = operatorRepository.save(new BusOperator("OP_COL", "Demo Coach", "Test", true));
        Bus bus = busRepository.save(new Bus(op, "COL-BUS-1", "Sleeper", BusType.AC_SLEEPER, 1, "[]", true));
        seatL1 = seatRepository.save(new Seat(bus, "L1", SeatDeck.LOWER, SeatType.SLEEPER, 1, 1));
        BusRoute route = routeRepository.save(new BusRoute(pnq, bom, 150, 210, true, true));
        schedule = scheduleRepository.save(new BusSchedule(
                route, bus, LocalDate.of(2027, 1, 10),
                Instant.parse("2027-01-10T01:30:00Z"),
                Instant.parse("2027-01-10T05:00:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));

        bookingRepository.save(new Booking(
                existingDisplayCode,
                tokenService.sha256Hex(existingToken),
                schedule,
                BookingStatus.DRAFT,
                "existing@example.com",
                "+919000000000",
                new BigDecimal("699.00"),
                FIXED_NOW_UTC.minus(5, ChronoUnit.MINUTES),
                FIXED_NOW_UTC.plus(10, ChronoUnit.MINUTES),
                true
        ));
    }

    @AfterEach
    void tearDown() {
        reset(tokenService);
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
    void retriesRealDisplayCodeCollisionOnceAndLeavesNoPartialRows() throws Exception {
        String failedToken = "failed-token-000000000000000000000000000002";
        String winningToken = "winning-token-00000000000000000000000000003";

        when(tokenService.generateDisplayCode()).thenReturn(existingDisplayCode, "RV-D-WIN001");
        when(tokenService.generateAccessToken()).thenReturn(failedToken, winningToken);

        MvcResult result = mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload()))
                .andExpect(status().isCreated())
                .andExpect(header().string(BookingController.BOOKING_TOKEN_HEADER, winningToken))
                .andExpect(jsonPath("$.displayCode", is("RV-D-WIN001")))
                .andReturn();

        assertThat(result.getResponse().getHeader(BookingController.BOOKING_TOKEN_HEADER))
                .isEqualTo(winningToken)
                .isNotEqualTo(failedToken);
        assertThat(bookingRepository.count()).isEqualTo(2); // existing + 1 winner
        assertThat(passengerRepository.count()).isEqualTo(1);
        assertThat(bookingSeatRepository.count()).isEqualTo(1);
        assertThat(bookingRepository.findByAccessTokenHash(tokenService.sha256Hex(failedToken))).isEmpty();
        assertThat(bookingRepository.findByAccessTokenHash(tokenService.sha256Hex(winningToken))).isPresent();
    }

    @Test
    void returnsConflictAndLeavesNoPartialRowsAfterThreeRealTokenHashCollisions() throws Exception {
        when(tokenService.generateDisplayCode()).thenReturn("RV-D-TRY001", "RV-D-TRY002", "RV-D-TRY003");
        when(tokenService.generateAccessToken()).thenReturn(existingToken, existingToken, existingToken);

        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload()))
                .andExpect(status().isConflict())
                .andExpect(header().doesNotExist(BookingController.BOOKING_TOKEN_HEADER))
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.code", is("BOOKING_CONFLICT")));

        assertThat(bookingRepository.count()).isEqualTo(1); // only pre-existing booking remains
        assertThat(passengerRepository.count()).isZero();
        assertThat(bookingSeatRepository.count()).isZero();
    }

    private String payload() {
        return """
                {
                  "scheduleId": %d,
                  "contactEmail": "retry@example.com",
                  "contactPhone": "+919111111111",
                  "passengers": [
                    { "seatId": %d, "fullName": "Retry Rider", "age": 29, "gender": "FEMALE" }
                  ]
                }
                """.formatted(schedule.getId(), seatL1.getId());
    }
}
