package com.busbooking.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.busbooking.entity.Bus;
import com.busbooking.entity.BusOperator;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.City;
import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.ScheduleStatus;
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
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@ActiveProfiles("test")
class BusDiscoveryApiIntegrationTest {

    // 2026-12-27T19:00:00Z == 2026-12-28T00:30:00+05:30 in Asia/Kolkata.
    // Intentionally straddles midnight to verify IST service_date vs UTC instant rules.
    private static final Instant FIXED_NOW = Instant.parse("2026-12-27T19:00:00Z");
    private static final LocalDate IST_TODAY = LocalDate.of(2026, 12, 28);
    private static final LocalDate IST_YESTERDAY = LocalDate.of(2026, 12, 27);
    private static final LocalDate IST_FUTURE = LocalDate.of(2026, 12, 29);

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }
    }

    @Autowired private WebApplicationContext context;
    @Autowired private BookingSeatRepository bookingSeatRepository;
    @Autowired private BookingPassengerRepository passengerRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private BusScheduleRepository scheduleRepository;
    @Autowired private BusRouteRepository routeRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private BusOperatorRepository operatorRepository;
    @Autowired private CityRepository cityRepository;

    private MockMvc mockMvc;
    private Bus acSleeperBus;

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
        City goi = cityRepository.save(new City("GOI", "Goa", "Goa", true));
        City blr = cityRepository.save(new City("BLR", "Bengaluru", "Karnataka", true));
        City inactiveCity = cityRepository.save(new City("DEL", "Delhi", "Delhi", false));

        BusOperator op = operatorRepository.save(
                new BusOperator("TEST_OP", "Sample Test Coach", "Synthetic test fixture", true)
        );

        acSleeperBus = busRepository.save(new Bus(
                op, "TEST-BUS-1", "Demo AC Sleeper", BusType.AC_SLEEPER, 20,
                "[\"AC\",\"Charging Point\"]", true
        ));
        Bus nonAcSleeperBus = busRepository.save(new Bus(
                op, "TEST-BUS-2", "Demo Non-AC Sleeper", BusType.NON_AC_SLEEPER, 24,
                "[\"Reading Light\"]", true
        ));
        Bus acSeaterBus = busRepository.save(new Bus(
                op, "TEST-BUS-3", "Demo AC Seater", BusType.AC_SEATER, 36,
                "{malformed-json", true
        ));
        Bus nonAcSeaterBus = busRepository.save(new Bus(
                op, "TEST-BUS-4", "Demo Non-AC Seater", BusType.NON_AC_SEATER, 40,
                null, true
        ));

        BusRoute pnqBom = routeRepository.save(new BusRoute(pnq, bom, 150, 210, true, true));
        routeRepository.save(new BusRoute(bom, pnq, 150, 210, true, true));
        BusRoute inactiveRoute = routeRepository.save(new BusRoute(pnq, goi, 450, 600, false, true)); // inactive route
        routeRepository.save(new BusRoute(pnq, inactiveCity, 1400, 1500, true, true)); // inactive dest city
        routeRepository.save(new BusRoute(pnq, blr, 840, 900, true, true));

        // Scheduled departure on an inactive route (both cities active) -> must be excluded from search
        scheduleRepository.save(new BusSchedule(
                inactiveRoute, acSleeperBus, IST_TODAY,
                Instant.parse("2026-12-28T05:00:00Z"), Instant.parse("2026-12-28T15:00:00Z"),
                new BigDecimal("1199.00"), ScheduleStatus.SCHEDULED, true
        ));

        // Past departure on IST today (18:30Z < 19:00Z FIXED_NOW) -> must be excluded
        scheduleRepository.save(new BusSchedule(
                pnqBom, acSleeperBus, IST_TODAY,
                Instant.parse("2026-12-27T18:30:00Z"), Instant.parse("2026-12-27T22:00:00Z"),
                new BigDecimal("400.00"), ScheduleStatus.SCHEDULED, true
        ));
        // Future departures on IST today (still UTC date 2026-12-27 or 2026-12-28!)
        scheduleRepository.save(new BusSchedule(
                pnqBom, acSleeperBus, IST_TODAY,
                Instant.parse("2026-12-27T20:00:00Z"), Instant.parse("2026-12-27T23:30:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));
        scheduleRepository.save(new BusSchedule(
                pnqBom, nonAcSleeperBus, IST_TODAY,
                Instant.parse("2026-12-28T01:00:00Z"), Instant.parse("2026-12-28T04:30:00Z"),
                new BigDecimal("500.00"), ScheduleStatus.SCHEDULED, true
        ));
        scheduleRepository.save(new BusSchedule(
                pnqBom, acSeaterBus, IST_TODAY,
                Instant.parse("2026-12-28T02:00:00Z"), Instant.parse("2026-12-28T05:30:00Z"),
                new BigDecimal("850.00"), ScheduleStatus.SCHEDULED, true
        ));
        scheduleRepository.save(new BusSchedule(
                pnqBom, nonAcSeaterBus, IST_TODAY,
                Instant.parse("2026-12-28T03:00:00Z"), Instant.parse("2026-12-28T06:30:00Z"),
                new BigDecimal("350.00"), ScheduleStatus.SCHEDULED, true
        ));
        // Cancelled schedule -> must be excluded
        scheduleRepository.save(new BusSchedule(
                pnqBom, acSleeperBus, IST_TODAY,
                Instant.parse("2026-12-28T04:00:00Z"), Instant.parse("2026-12-28T07:30:00Z"),
                new BigDecimal("600.00"), ScheduleStatus.CANCELLED, true
        ));
    }

    @Test
    void citiesEndpointReturnsActiveCitiesSortedAndSupportsPrefixSearch() throws Exception {
        mockMvc.perform(get("/api/v1/cities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[*].code", contains("BLR", "GOI", "BOM", "PNQ")));

        mockMvc.perform(get("/api/v1/cities").param("q", "  pu "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].code", is("PNQ")))
                .andExpect(jsonPath("$[0].name", is("Pune")));

        mockMvc.perform(get("/api/v1/cities").param("q", "BO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].code", is("BOM")));

        // LIKE wildcard characters must not match all cities
        mockMvc.perform(get("/api/v1/cities").param("q", "%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void routesEndpointFiltersDirectedActiveRoutesAndValidatesCities() throws Exception {
        mockMvc.perform(get("/api/v1/routes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/v1/routes").param("origin", "pnq"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].destination.code", contains("BLR", "BOM")));

        mockMvc.perform(get("/api/v1/routes").param("destination", "PNQ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].origin.code", is("BOM")));

        mockMvc.perform(get("/api/v1/routes").param("origin", "BOM").param("destination", "BLR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/routes").param("destination", "DEL"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)));

        // Equal city names must break ties deterministically by origin/destination city code, then route ID
        City sameNameB = cityRepository.save(new City("XXB", "Alpha", "State B", true));
        City sameNameA = cityRepository.save(new City("XXA", "Alpha", "State A", true));
        City destZ = cityRepository.save(new City("ZZZ", "Omega", "State Z", true));
        City destY = cityRepository.save(new City("YYY", "Omega", "State Y", true));
        routeRepository.save(new BusRoute(sameNameB, destZ, 100, 120, true, true));
        routeRepository.save(new BusRoute(sameNameA, destZ, 100, 120, true, true));
        routeRepository.save(new BusRoute(sameNameA, destY, 100, 120, true, true));

        mockMvc.perform(get("/api/v1/routes").param("destination", "ZZZ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].origin.code", contains("XXA", "XXB")));

        mockMvc.perform(get("/api/v1/routes").param("origin", "XXA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].destination.code", contains("YYY", "ZZZ")));

        mockMvc.perform(get("/api/v1/routes").param("origin", "XYZ"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void busSearchRespectsIstBoundaryFiltersSortingPaginationAndDtoContract() throws Exception {
        // UTC date 2026-12-27 is already past in Asia/Kolkata -> 400
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ")
                        .param("destination", "BOM")
                        .param("date", IST_YESTERDAY.toString()))
                .andExpect(status().isBadRequest());

        // Same city -> 400
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ")
                        .param("destination", "PNQ")
                        .param("date", IST_TODAY.toString()))
                .andExpect(status().isBadRequest());

        // Inactive origin or destination city -> 400
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "DEL")
                        .param("destination", "BOM")
                        .param("date", IST_TODAY.toString()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ")
                        .param("destination", "DEL")
                        .param("date", IST_TODAY.toString()))
                .andExpect(status().isBadRequest());

        // Scheduled departure on an inactive route (both cities active) -> excluded from results
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ")
                        .param("destination", "GOI")
                        .param("date", IST_TODAY.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(0)))
                .andExpect(jsonPath("$.totalElements", is(0)));

        // Missing required param -> 400
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ")
                        .param("destination", "BOM"))
                .andExpect(status().isBadRequest());

        // Invalid sort & pagination bounds -> 400
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ").param("destination", "BOM")
                        .param("date", IST_TODAY.toString()).param("sort", "drop_table"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ").param("destination", "BOM")
                        .param("date", IST_TODAY.toString()).param("size", "51"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ").param("destination", "BOM")
                        .param("date", IST_TODAY.toString()).param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ").param("destination", "BOM")
                        .param("date", IST_TODAY.toString()).param("maxFare", "-1"))
                .andExpect(status().isBadRequest());

        // Default sort (departure_asc): 4 future SCHEDULED buses (past & cancelled excluded)
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "pnq")
                        .param("destination", "bom")
                        .param("date", IST_TODAY.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(4)))
                .andExpect(jsonPath("$.totalElements", is(4)))
                .andExpect(jsonPath("$.totalPages", is(1)))
                .andExpect(jsonPath("$.first", is(true)))
                .andExpect(jsonPath("$.last", is(true)))
                .andExpect(jsonPath("$.results[0].busType", is("AC_SLEEPER")))
                .andExpect(jsonPath("$.results[0].departureAtUtc", is("2026-12-27T20:00:00Z")))
                .andExpect(jsonPath("$.results[0].displayTimezone", is("Asia/Kolkata")))
                .andExpect(jsonPath("$.results[0].durationMinutes", is(210)))
                .andExpect(jsonPath("$.results[0].amenities", contains("AC", "Charging Point")))
                .andExpect(jsonPath("$.results[0].isSample", is(true)))
                .andExpect(jsonPath("$.results[0].availableSeats").doesNotExist());

        // fare_asc & fare_desc + inclusive maxFare
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ").param("destination", "BOM")
                        .param("date", IST_TODAY.toString())
                        .param("maxFare", "699.00")
                        .param("sort", "fare_asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(3)))
                .andExpect(jsonPath("$.results[*].baseFareInr", contains(350.0, 500.0, 699.0)));

        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ").param("destination", "BOM")
                        .param("date", IST_TODAY.toString())
                        .param("sort", "fare_desc")
                        .param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(2)))
                .andExpect(jsonPath("$.totalElements", is(4)))
                .andExpect(jsonPath("$.totalPages", is(2)))
                .andExpect(jsonPath("$.first", is(true)))
                .andExpect(jsonPath("$.last", is(false)))
                .andExpect(jsonPath("$.results[*].baseFareInr", contains(850.0, 699.0)));

        // Every BusType filter works
        for (BusType type : BusType.values()) {
            mockMvc.perform(get("/api/v1/buses/search")
                            .param("origin", "PNQ").param("destination", "BOM")
                            .param("date", IST_TODAY.toString())
                            .param("busType", type.name()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.results", hasSize(1)))
                    .andExpect(jsonPath("$.results[0].busType", is(type.name())));
        }

        // Valid empty search result
        mockMvc.perform(get("/api/v1/buses/search")
                        .param("origin", "PNQ").param("destination", "BLR")
                        .param("date", IST_FUTURE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(0)))
                .andExpect(jsonPath("$.totalElements", is(0)))
                .andExpect(jsonPath("$.totalPages", is(0)));
    }

    @Test
    void busDetailsReturnsDtoOr404WithoutBookingData() throws Exception {
        mockMvc.perform(get("/api/v1/buses/{id}", acSleeperBus.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(acSleeperBus.getId().intValue())))
                .andExpect(jsonPath("$.modelName", is("Demo AC Sleeper")))
                .andExpect(jsonPath("$.busType", is("AC_SLEEPER")))
                .andExpect(jsonPath("$.totalSeats", is(20)))
                .andExpect(jsonPath("$.operatorName", is("Sample Test Coach")))
                .andExpect(jsonPath("$.amenities", contains("AC", "Charging Point")))
                .andExpect(jsonPath("$.isSample", is(true)))
                .andExpect(jsonPath("$.bookings").doesNotExist())
                .andExpect(jsonPath("$.passengers").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        mockMvc.perform(get("/api/v1/buses/{id}", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)));

        mockMvc.perform(get("/api/v1/buses/not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)));
    }
}
