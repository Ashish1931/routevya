package com.busbooking.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.busbooking.BusBookingApplication;
import com.busbooking.config.AppProperties;
import com.busbooking.config.BookingExpiryProperties;
import com.busbooking.config.TimeConfig;
import com.busbooking.dto.BookingDraftDetailsResponse;
import com.busbooking.dto.BookingDraftDetailsSeatDto;
import com.busbooking.dto.CreateBookingDraftRequest;
import com.busbooking.dto.PassengerSeatRequest;
import com.busbooking.dto.SeatAvailabilityStatus;
import com.busbooking.dto.SeatMapItemDto;
import com.busbooking.dto.SeatMapResponse;
import com.busbooking.entity.Booking;
import com.busbooking.entity.BookingPassenger;
import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusOperator;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.City;
import com.busbooking.entity.Payment;
import com.busbooking.entity.PaymentEvent;
import com.busbooking.entity.Seat;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.PassengerGender;
import com.busbooking.entity.enums.PaymentEventProcessingStatus;
import com.busbooking.entity.enums.PaymentStatus;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.entity.enums.SeatDeck;
import com.busbooking.entity.enums.SeatType;
import com.busbooking.exception.ConflictException;
import com.busbooking.exception.GoneException;
import com.busbooking.exception.ResourceNotFoundException;
import com.busbooking.repository.BookingPassengerRepository;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.BookingSeatRepository;
import com.busbooking.repository.BusOperatorRepository;
import com.busbooking.repository.BusRepository;
import com.busbooking.repository.BusRouteRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.CityRepository;
import com.busbooking.repository.PaymentEventRepository;
import com.busbooking.repository.PaymentRepository;
import com.busbooking.repository.SeatRepository;
import com.busbooking.service.BookingDraftAttemptService;
import com.busbooking.service.BookingDraftService;
import com.busbooking.service.BookingExpirySweepBatchService;
import com.busbooking.service.BookingExpirySweepService;
import com.busbooking.service.BookingRetrievalService;
import com.busbooking.service.BookingTokenService;
import com.busbooking.service.DevSampleScheduleRefresher;
import com.busbooking.service.SeatAvailabilityService;
import com.busbooking.service.payment.BookingConfirmationService;
import com.busbooking.service.payment.PaymentCryptoAndMoney;
import com.busbooking.service.payment.PaymentEventReceiptService;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderEventType;
import com.busbooking.service.payment.PaymentProviderAdapter.VerifiedWebhookEvent;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Real MySQL 8.4 integration tests verifying:
 * - Flyway V1 -> V2 schema migration (and dev-only seed repeatability)
 * - Hibernate ddl-auto=validate against the Flyway-managed schema
 * - Composite FKs, unique constraints, generated active_flag behavior
 * - UTC DATETIME(3) persistence under a non-UTC JVM timezone (Asia/Kolkata)
 * - Repository queries using the DML-only routevya_app runtime account
 *
 * Enabled only when MYSQL_IT_ENABLED=true so standard H2 tests stay self-contained.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MYSQL_IT_ENABLED", matches = "true")
class MySqlSchemaIntegrationTest {

    @DynamicPropertySource
    static void registerMySqlProperties(DynamicPropertyRegistry registry) {
        // Mirror BusBookingApplication startup ordering before Flyway loads Connector/J.
        BusBookingApplication.ensureUtcDefaultTimezone();
        String url = envOrThrow("MYSQL_IT_URL");
        String upgradeUrl = System.getenv("MYSQL_IT_UPGRADE_URL");

        // Explicitly prove V1 -> V2 migration upgrade on a fresh V1 database if configured.
        if (upgradeUrl != null && !upgradeUrl.isBlank()) {
            String migUser = envOrThrow("MYSQL_IT_MIGRATOR_USER");
            String migPass = envOrThrow("MYSQL_IT_MIGRATOR_PASSWORD");
            Flyway v1Only = Flyway.configure()
                    .dataSource(upgradeUrl, migUser, migPass)
                    .locations("classpath:db/migration")
                    .target("1")
                    .load();
            v1Only.migrate();
            assertThat(v1Only.info().current().getVersion().getVersion()).isEqualTo("1");

            Flyway v2Upgrade = Flyway.configure()
                    .dataSource(upgradeUrl, migUser, migPass)
                    .locations("classpath:db/migration", "classpath:db/seed")
                    .load();
            v2Upgrade.migrate();
            assertThat(v2Upgrade.info().current().getVersion().getVersion()).isEqualTo("3");
            // Verify repeatable seed runs cleanly a second time without errors.
            v2Upgrade.migrate();
        }

        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> envOrThrow("MYSQL_IT_APP_USER"));
        registry.add("spring.datasource.password", () -> envOrThrow("MYSQL_IT_APP_PASSWORD"));
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.jdbc.time_zone", () -> "UTC");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> url);
        registry.add("spring.flyway.user", () -> envOrThrow("MYSQL_IT_MIGRATOR_USER"));
        registry.add("spring.flyway.password", () -> envOrThrow("MYSQL_IT_MIGRATOR_PASSWORD"));
        registry.add("spring.flyway.locations", () -> "classpath:db/migration,classpath:db/seed");
    }

    private static String envOrThrow(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required env var for MySQL IT: " + key);
        }
        return value;
    }

    @Autowired private Clock clock;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private CityRepository cityRepository;
    @Autowired private BusOperatorRepository operatorRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private BusRouteRepository routeRepository;
    @Autowired private BusScheduleRepository scheduleRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingPassengerRepository passengerRepository;
    @Autowired private BookingSeatRepository bookingSeatRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private PaymentEventRepository paymentEventRepository;
    @Autowired private BookingDraftService bookingDraftService;
    @Autowired private BookingTokenService bookingTokenService;
    @Autowired private AppProperties appProperties;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void schemaContainsAllNineTablesAndSeedIsMarkedSample() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()",
                String.class
        );
        assertThat(tables).contains(
                "platform_metadata",
                "cities",
                "bus_operators",
                "buses",
                "bus_routes",
                "bus_schedules",
                "seats",
                "bookings",
                "booking_passengers",
                "booking_seats",
                "payments",
                "payment_events"
        );
        assertThat(cityRepository.findByCode("PNQ")).isPresent();
        assertThat(routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM")).isPresent();
        assertThat(operatorRepository.findByCode("SAMPLE_OP_DEMO_EXP"))
                .get()
                .extracting(BusOperator::isSample)
                .isEqualTo(true);
    }

    @Test
    void enforcesUniqueCompositeForeignKeysActiveFlagExpiryAndUtcRoundTrip() {
        // Unique cities.code
        assertThatThrownBy(() -> cityRepository.saveAndFlush(new City("PNQ", "Duplicate", "MH", true)))
                .isInstanceOf(DataIntegrityViolationException.class);

        City c1 = cityRepository.findByCode("PNQ").orElseThrow();
        City c2 = cityRepository.findByCode("BOM").orElseThrow();
        BusRoute route = routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM").orElseThrow();
        Bus busA = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        Bus busB = busRepository.findByRegistrationCode("SAMPLE-BUS-002").orElseThrow();
        Seat seatA1 = seatRepository.findByBus_IdAndSeatCode(busA.getId(), "L1").orElseThrow();
        Seat seatA2 = seatRepository.findByBus_IdAndSeatCode(busA.getId(), "L2").orElseThrow();
        Seat seatB1 = seatRepository.findByBus_IdAndSeatCode(busB.getId(), "1A").orElseThrow();

        // UTC DATETIME(3) and LocalDate round-trip (BusBookingApplication enforces UTC JVM default,
        // so starting with -Duser.timezone=Asia/Kolkata still persists exact UTC and IST calendar date).
        Instant depUtc = Instant.parse("2027-01-10T01:30:00.123Z");
        Instant arrUtc = Instant.parse("2027-01-10T05:00:00.456Z");
        BusSchedule schedule = scheduleRepository.saveAndFlush(new BusSchedule(
                route, busA, LocalDate.of(2027, 1, 10),
                depUtc, arrUtc, new BigDecimal("650.00"), ScheduleStatus.SCHEDULED, true
        ));
        entityManager.clear();
        // Verify raw stored MySQL values FIRST so we distinguish write vs read shifts
        String rawServiceDate = jdbcTemplate.queryForObject(
                "SELECT CAST(service_date AS CHAR) FROM bus_schedules WHERE id = ?",
                String.class, schedule.getId()
        );
        String rawDepUtc = jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(departure_at_utc, '%Y-%m-%dT%H:%i:%s.%f') FROM bus_schedules WHERE id = ?",
                String.class, schedule.getId()
        );
        BusSchedule reloaded = scheduleRepository.findById(schedule.getId()).orElseThrow();
        assertThat(rawServiceDate).isEqualTo("2027-01-10");
        assertThat(rawDepUtc).isEqualTo("2027-01-10T01:30:00.123000");
        assertThat(reloaded.getDepartureAtUtc()).isEqualTo(depUtc);
        assertThat(reloaded.getArrivalAtUtc()).isEqualTo(arrUtc);
        assertThat(reloaded.getServiceDate()).isEqualTo(LocalDate.of(2027, 1, 10));

        // Verify UTC Instant reads remain accurate even if JVM timezone changes to Asia/Kolkata
        TimeZone originalTz = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
            assertThat(clock.instant()).isNotNull();
            assertThat(clock.getZone().getId()).isEqualTo("Z");
            entityManager.clear();
            BusSchedule reloadedIst = scheduleRepository.findById(schedule.getId()).orElseThrow();
            assertThat(reloadedIst.getDepartureAtUtc()).isEqualTo(depUtc);
            assertThat(reloadedIst.getArrivalAtUtc()).isEqualTo(arrUtc);
        } finally {
            TimeZone.setDefault(originalTz);
        }

        // Verify duplicate (bus_id, departure_at_utc) rejected
        assertThatThrownBy(() -> scheduleRepository.saveAndFlush(new BusSchedule(
                route, busA, LocalDate.of(2027, 1, 10),
                depUtc, arrUtc, new BigDecimal("650.00"), ScheduleStatus.SCHEDULED, true
        ))).isInstanceOf(DataIntegrityViolationException.class);

        // Verify duplicate (bus_id, seat_code) rejected
        assertThatThrownBy(() -> seatRepository.saveAndFlush(
                new Seat(busA, "L1", SeatDeck.LOWER, SeatType.SLEEPER, 1, 1)
        )).isInstanceOf(DataIntegrityViolationException.class);

        // Verify repository lookup on schedule
        assertThat(scheduleRepository.findByRoute_IdAndServiceDateAndStatus(
                route.getId(), LocalDate.of(2027, 1, 10), ScheduleStatus.SCHEDULED
        )).extracting(BusSchedule::getId).contains(schedule.getId());

        // Create two booking drafts with distinct synthetic hashes
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        Instant expires = now.plus(15, ChronoUnit.MINUTES);
        String hash1 = "a".repeat(64);
        String hash2 = "b".repeat(64);
        Booking b1 = bookingRepository.saveAndFlush(new Booking(
                "RV-IT-0001", hash1, schedule, BookingStatus.DRAFT,
                "it1@example.com", "+910000000001", new BigDecimal("650.00"), now, expires, true
        ));
        Booking b2 = bookingRepository.saveAndFlush(new Booking(
                "RV-IT-0002", hash2, schedule, BookingStatus.DRAFT,
                "it2@example.com", "+910000000002", new BigDecimal("650.00"), now, expires, true
        ));

        // Verify opaque hash & expiry queries
        assertThat(bookingRepository.findByAccessTokenHash(hash1)).isPresent();
        assertThat(bookingRepository.findByDisplayCode("RV-IT-0001")).isPresent();
        assertThat(bookingRepository.findByStatusAndExpiresAtUtcLessThanEqual(
                BookingStatus.DRAFT, expires.plusSeconds(1)
        )).extracting(Booking::getId).contains(b1.getId(), b2.getId());

        // Duplicate display_code & access_token_hash rejected
        assertThatThrownBy(() -> bookingRepository.saveAndFlush(new Booking(
                "RV-IT-0001", "c".repeat(64), schedule, BookingStatus.DRAFT,
                "dup@example.com", "+910000000003", new BigDecimal("650.00"), now, expires, true
        ))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> bookingRepository.saveAndFlush(new Booking(
                "RV-IT-0003", hash1, schedule, BookingStatus.DRAFT,
                "dup@example.com", "+910000000003", new BigDecimal("650.00"), now, expires, true
        ))).isInstanceOf(DataIntegrityViolationException.class);

        BookingPassenger p1 = passengerRepository.saveAndFlush(
                new BookingPassenger(b1, "Test Passenger One", 28, PassengerGender.FEMALE)
        );
        BookingPassenger p2 = passengerRepository.saveAndFlush(
                new BookingPassenger(b2, "Test Passenger Two", 31, PassengerGender.MALE)
        );

        // Hold Seat A1 for Booking 1 -> generated active_flag must be 1
        BookingSeat bs1 = bookingSeatRepository.saveAndFlush(new BookingSeat(
                b1, schedule, busA, seatA1, p1, new BigDecimal("650.00"), SeatAllocationStatus.HELD
        ));
        Byte activeFlag = jdbcTemplate.queryForObject(
                "SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bs1.getId()
        );
        assertThat(activeFlag).isEqualTo((byte) 1);
        assertThat(bookingSeatRepository.findBySchedule_IdAndActiveFlag(schedule.getId(), (byte) 1))
                .extracting(BookingSeat::getId)
                .containsExactly(bs1.getId());

        // Duplicate active hold on same (schedule, seat) rejected by uk_bseats_active_seat
        assertThatThrownBy(() -> bookingSeatRepository.saveAndFlush(new BookingSeat(
                b2, schedule, busA, seatA1, p2, new BigDecimal("650.00"), SeatAllocationStatus.HELD
        ))).isInstanceOf(DataIntegrityViolationException.class);

        // Cross-booking passenger assignment rejected by fk_bseats_booking_passenger
        assertThatThrownBy(() -> bookingSeatRepository.saveAndFlush(new BookingSeat(
                b1, schedule, busA, seatA2, p2, new BigDecimal("650.00"), SeatAllocationStatus.HELD
        )))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_bseats_booking_passenger");

        // Same passenger assigned to a second active seat rejected by uk_bseats_active_passenger
        assertThatThrownBy(() -> bookingSeatRepository.saveAndFlush(new BookingSeat(
                b1, schedule, busA, seatA2, p1, new BigDecimal("650.00"), SeatAllocationStatus.HELD
        )))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_bseats_active_passenger");

        // Seat from wrong bus rejected by fk_bseats_seat_bus / fk_bseats_schedule_bus
        assertThatThrownBy(() -> bookingSeatRepository.saveAndFlush(new BookingSeat(
                b2, schedule, busA, seatB1, p2, new BigDecimal("650.00"), SeatAllocationStatus.HELD
        )))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_bseats_seat_bus");

        // Booking-seat schedule mismatch (same bus, different schedule) rejected by fk_bseats_booking_schedule
        BusSchedule scheduleB = scheduleRepository.saveAndFlush(new BusSchedule(
                route, busA, LocalDate.of(2027, 1, 10),
                depUtc.plus(4, ChronoUnit.HOURS), arrUtc.plus(4, ChronoUnit.HOURS),
                new BigDecimal("650.00"), ScheduleStatus.SCHEDULED, true
        ));
        assertThatThrownBy(() -> bookingSeatRepository.saveAndFlush(new BookingSeat(
                b2, scheduleB, busA, seatA2, p2, new BigDecimal("650.00"), SeatAllocationStatus.HELD
        )))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_bseats_booking_schedule");

        // Release/expire Booking 1's seat -> active_flag and active_passenger_flag both flip to NULL,
        // audit row retained, seat re-holdable by Booking 2, AND passenger 1 can hold a new seat (seatA2).
        bs1.setAllocationStatus(SeatAllocationStatus.EXPIRED);
        bookingSeatRepository.saveAndFlush(bs1);
        Byte expiredFlag = jdbcTemplate.queryForObject(
                "SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bs1.getId()
        );
        Byte expiredPassengerFlag = jdbcTemplate.queryForObject(
                "SELECT active_passenger_flag FROM booking_seats WHERE id = ?", Byte.class, bs1.getId()
        );
        assertThat(expiredFlag).isNull();
        assertThat(expiredPassengerFlag).isNull();

        BookingSeat bs2 = bookingSeatRepository.saveAndFlush(new BookingSeat(
                b2, schedule, busA, seatA1, p2, new BigDecimal("650.00"), SeatAllocationStatus.HELD
        ));
        BookingSeat p1Reassigned = bookingSeatRepository.saveAndFlush(new BookingSeat(
                b1, schedule, busA, seatA2, p1, new BigDecimal("650.00"), SeatAllocationStatus.HELD
        ));
        assertThat(bs2.getId()).isNotEqualTo(bs1.getId());
        assertThat(p1Reassigned.getId()).isNotEqualTo(bs1.getId());
        assertThat(bookingSeatRepository.findBySchedule_IdAndActiveFlag(schedule.getId(), (byte) 1))
                .extracting(BookingSeat::getId)
                .containsExactlyInAnyOrder(bs2.getId(), p1Reassigned.getId());
        assertThat(bookingSeatRepository.findByBooking_Id(b1.getId()))
                .extracting(BookingSeat::getAllocationStatus)
                .containsExactlyInAnyOrder(SeatAllocationStatus.EXPIRED, SeatAllocationStatus.HELD);
        assertThat(c1.getCode()).isNotEqualTo(c2.getCode());
    }

    @Test
    void repeatableSeedSqlExecutesTwiceIdempotentlyAgainstMySql84() throws Exception {
        String url = envOrThrow("MYSQL_IT_URL");
        String migUser = envOrThrow("MYSQL_IT_MIGRATOR_USER");
        String migPass = envOrThrow("MYSQL_IT_MIGRATOR_PASSWORD");

        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(
                new ClassPathResource("db/seed/R__seed_dev_sample_data.sql")
        );

        try (Connection conn = DriverManager.getConnection(url, migUser, migPass)) {
            populator.populate(conn);
            int citiesFirst = countTable("cities");
            int operatorsFirst = countTable("bus_operators");
            int busesFirst = countTable("buses");
            int routesFirst = countTable("bus_routes");
            int seatsFirst = countTable("seats");
            int schedulesFirst = countTable("bus_schedules");

            // Execute the EXACT SQL script a second time (bypassing Flyway checksum cache).
            populator.populate(conn);
            assertThat(countTable("cities")).isEqualTo(citiesFirst).isEqualTo(4);
            assertThat(countTable("bus_operators")).isEqualTo(operatorsFirst).isEqualTo(2);
            assertThat(countTable("buses")).isEqualTo(busesFirst).isEqualTo(2);
            assertThat(countTable("bus_routes")).isEqualTo(routesFirst).isEqualTo(4);
            assertThat(countTable("seats")).isEqualTo(seatsFirst).isEqualTo(16);
            assertThat(countTable("bus_schedules")).isEqualTo(schedulesFirst).isGreaterThanOrEqualTo(3);

            // Confirm all synthetic seed rows retain is_sample = TRUE and expected sample fare.
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM bus_operators WHERE is_sample = FALSE", Integer.class
            )).isZero();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM buses WHERE is_sample = FALSE", Integer.class
            )).isZero();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM bus_routes WHERE is_sample = FALSE", Integer.class
            )).isZero();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM bus_schedules WHERE is_sample = FALSE", Integer.class
            )).isZero();
            BigDecimal seededFare = jdbcTemplate.queryForObject(
                    "SELECT s.base_fare_inr FROM bus_schedules s "
                            + "JOIN bus_routes r ON s.route_id = r.id "
                            + "JOIN cities o ON r.origin_city_id = o.id AND o.code = 'PNQ' "
                            + "JOIN cities d ON r.destination_city_id = d.id AND d.code = 'BOM' "
                            + "JOIN buses b ON s.bus_id = b.id AND b.registration_code = 'SAMPLE-BUS-001' "
                            + "WHERE s.service_date = DATE('2026-12-28')",
                    BigDecimal.class
            );
            assertThat(seededFare).isEqualByComparingTo("699.00");
        }
    }

    private int countTable(String table) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }

    @Test
    void phase3BDiscoveryAndSearchQueriesRunCleanlyOnMySql84() {
        // City prefix query including wildcard escaping
        assertThat(cityRepository.findActiveByNameOrCodePrefix("pu"))
                .extracting(City::getCode)
                .containsExactly("PNQ");
        assertThat(cityRepository.findActiveByNameOrCodePrefix("\\%")).isEmpty();

        // Directed route query with EntityGraph
        assertThat(routeRepository.findActiveRoutes("PNQ", "BOM")).hasSize(1);
        assertThat(routeRepository.findActiveRoutes("BOM", "PNQ")).hasSize(1);

        // Bus details EntityGraph query
        Bus seededBus = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        assertThat(busRepository.findWithOperatorById(seededBus.getId()))
                .get()
                .extracting(b -> b.getOperator().getName())
                .isEqualTo("Routevya Demo Express");

        // Multi-record pagination & sorting across BOTH seeded PNQ->BOM schedules on 2026-12-28
        Sort fareAsc = Sort.by(
                Sort.Order.asc("baseFareInr"),
                Sort.Order.asc("departureAtUtc"),
                Sort.Order.asc("id")
        );
        Instant beforeBoth = Instant.parse("2026-12-27T00:00:00Z");

        Page<BusSchedule> page0 = scheduleRepository.searchScheduled(
                "PNQ", "BOM", LocalDate.of(2026, 12, 28), beforeBoth, null, null,
                PageRequest.of(0, 1, fareAsc)
        );
        assertThat(page0.getTotalElements()).isEqualTo(2L);
        assertThat(page0.getTotalPages()).isEqualTo(2);
        assertThat(page0.isFirst()).isTrue();
        assertThat(page0.isLast()).isFalse();
        assertThat(page0.getContent()).hasSize(1);
        assertThat(page0.getContent().get(0).getBaseFareInr()).isEqualByComparingTo("499.00");
        assertThat(page0.getContent().get(0).getBus().getOperator().getName()).isEqualTo("Sample Western Coach");

        Page<BusSchedule> page1 = scheduleRepository.searchScheduled(
                "PNQ", "BOM", LocalDate.of(2026, 12, 28), beforeBoth, null, null,
                PageRequest.of(1, 1, fareAsc)
        );
        assertThat(page1.getTotalElements()).isEqualTo(2L);
        assertThat(page1.getTotalPages()).isEqualTo(2);
        assertThat(page1.isFirst()).isFalse();
        assertThat(page1.isLast()).isTrue();
        assertThat(page1.getContent()).hasSize(1);
        assertThat(page1.getContent().get(0).getBaseFareInr()).isEqualByComparingTo("699.00");
        assertThat(page1.getContent().get(0).getBus().getOperator().getName()).isEqualTo("Routevya Demo Express");

        // Inactive route exclusion (both cities active, route is_active = false)
        City nsk = null;
        City str = null;
        BusRoute inactiveRoute = null;
        BusSchedule inactiveSchedule = null;
        try {
            nsk = cityRepository.saveAndFlush(new City("NSK", "Nashik", "Maharashtra", true));
            str = cityRepository.saveAndFlush(new City("STR", "Satara", "Maharashtra", true));
            inactiveRoute = routeRepository.saveAndFlush(new BusRoute(nsk, str, 320, 420, false, true));
            inactiveSchedule = scheduleRepository.saveAndFlush(new BusSchedule(
                    inactiveRoute, seededBus, LocalDate.of(2027, 2, 1),
                    Instant.parse("2027-02-01T02:00:00Z"), Instant.parse("2027-02-01T09:00:00Z"),
                    new BigDecimal("550.00"), ScheduleStatus.SCHEDULED, true
            ));

            assertThat(routeRepository.findActiveRoutes("NSK", "STR")).isEmpty();
            Page<BusSchedule> inactiveSearch = scheduleRepository.searchScheduled(
                    "NSK", "STR", LocalDate.of(2027, 2, 1), Instant.parse("2027-01-31T00:00:00Z"),
                    null, null, PageRequest.of(0, 10, fareAsc)
            );
            assertThat(inactiveSearch.getTotalElements()).isZero();
            assertThat(inactiveSearch.getContent()).isEmpty();
        } finally {
            // Clean up synthetic test records so table-count assertions in other tests stay order-independent.
            if (inactiveSchedule != null) {
                scheduleRepository.deleteById(inactiveSchedule.getId());
                scheduleRepository.flush();
            }
            if (inactiveRoute != null) {
                routeRepository.deleteById(inactiveRoute.getId());
                routeRepository.flush();
            }
            if (nsk != null) {
                cityRepository.deleteById(nsk.getId());
            }
            if (str != null) {
                cityRepository.deleteById(str.getId());
            }
            cityRepository.flush();
        }
    }

    @Test
    void devSampleScheduleRefresherPopulatesFutureIstSchedulesIdempotentlyOnMySql84() {
        // 2027-01-05 19:00 UTC == 2027-01-06 00:30 IST
        Clock fixedClock = Clock.fixed(Instant.parse("2027-01-05T19:00:00Z"), ZoneOffset.UTC);
        Set<Long> beforeIds = scheduleRepository.findAll().stream()
                .map(BusSchedule::getId)
                .collect(Collectors.toSet());
        List<Long> createdIds = new ArrayList<>();

        try {
            DevSampleScheduleRefresher refresher =
                    new DevSampleScheduleRefresher(routeRepository, busRepository, scheduleRepository, fixedClock, 3);

            int firstRunCreated = refresher.refreshUpcomingSchedules();
            int secondRunCreated = refresher.refreshUpcomingSchedules();

            assertThat(firstRunCreated).isEqualTo(15);
            assertThat(secondRunCreated).isZero();

            List<BusSchedule> created = scheduleRepository.findAll().stream()
                    .filter(s -> !beforeIds.contains(s.getId()))
                    .toList();
            assertThat(created).hasSize(15);
            created.forEach(s -> createdIds.add(s.getId()));

            assertThat(created).allSatisfy(s -> {
                assertThat(s.isSample()).isTrue();
                assertThat(s.getServiceDate()).isBetween(LocalDate.of(2027, 1, 7), LocalDate.of(2027, 1, 9));
            });

            // Verify raw MySQL storage of IST service_date and UTC departure_at_utc on a refreshed schedule
            BusSchedule morning = created.stream()
                    .filter(s -> s.getServiceDate().equals(LocalDate.of(2027, 1, 7))
                            && s.getBaseFareInr().compareTo(new BigDecimal("699.00")) == 0)
                    .findFirst()
                    .orElseThrow();
            String rawDate = jdbcTemplate.queryForObject(
                    "SELECT CAST(service_date AS CHAR) FROM bus_schedules WHERE id = ?",
                    String.class, morning.getId()
            );
            String rawDep = jdbcTemplate.queryForObject(
                    "SELECT DATE_FORMAT(departure_at_utc, '%Y-%m-%dT%H:%i:%s.%f') FROM bus_schedules WHERE id = ?",
                    String.class, morning.getId()
            );
            assertThat(rawDate).isEqualTo("2027-01-07");
            assertThat(rawDep).isEqualTo("2027-01-07T01:30:00.000000");
        } finally {
            if (!createdIds.isEmpty()) {
                scheduleRepository.deleteAllById(createdIds);
                scheduleRepository.flush();
            }
        }
    }

    @Test
    void devSampleScheduleRefresherSkipsInactiveCityOnMySql84AndRestoresState() {
        Clock fixedClock = Clock.fixed(Instant.parse("2027-01-05T19:00:00Z"), ZoneOffset.UTC);
        Set<Long> beforeIds = scheduleRepository.findAll().stream()
                .map(BusSchedule::getId)
                .collect(Collectors.toSet());
        City blr = cityRepository.findByCode("BLR").orElseThrow();
        Long blrId = blr.getId();
        boolean originalBlrActive = blr.isActive();

        try {
            jdbcTemplate.update("UPDATE cities SET is_active = FALSE WHERE id = ?", blrId);
            entityManager.clear();

            DevSampleScheduleRefresher refresher =
                    new DevSampleScheduleRefresher(routeRepository, busRepository, scheduleRepository, fixedClock, 1);

            // 5 templates minus PNQ->BLR (inactive destination city BLR) == 4 created
            int createdCount = refresher.refreshUpcomingSchedules();
            assertThat(createdCount).isEqualTo(4);

            List<BusSchedule> created = scheduleRepository.findAll().stream()
                    .filter(s -> !beforeIds.contains(s.getId()))
                    .toList();
            assertThat(created).hasSize(4);
            assertThat(created).noneMatch(s -> s.getBaseFareInr().compareTo(new BigDecimal("1399.00")) == 0);
        } finally {
            try {
                List<Long> createdIds = scheduleRepository.findAll().stream()
                        .map(BusSchedule::getId)
                        .filter(id -> !beforeIds.contains(id))
                        .toList();
                if (!createdIds.isEmpty()) {
                    scheduleRepository.deleteAllById(createdIds);
                    scheduleRepository.flush();
                }
            } finally {
                jdbcTemplate.update("UPDATE cities SET is_active = ? WHERE id = ?", originalBlrActive, blrId);
                entityManager.clear();
            }
        }
    }

    @Test
    void seatMapAvailabilityExecutesCorrectlyAndOrderIndependentlyOnMySql84() {
        Instant fixedNow = Instant.parse("2027-01-20T10:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);

        BusRoute route = routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM").orElseThrow();
        Bus bus = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        Seat l1 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L1").orElseThrow();
        Seat l2 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L2").orElseThrow();
        Seat l3 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L3").orElseThrow();
        Seat l4 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L4").orElseThrow();
        Seat u1 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "U1").orElseThrow();

        BusSchedule schedule = null;
        List<Long> bookingIds = new ArrayList<>();
        List<Long> passengerIds = new ArrayList<>();
        List<Long> bookingSeatIds = new ArrayList<>();

        try {
            schedule = scheduleRepository.saveAndFlush(new BusSchedule(
                    route, bus, LocalDate.of(2027, 2, 15),
                    Instant.parse("2027-02-15T01:30:00Z"),
                    Instant.parse("2027-02-15T05:00:00Z"),
                    new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
            ));

            Booking bHeld = bookingRepository.saveAndFlush(new Booking(
                    "RV-SM-1", "1".repeat(64), schedule, BookingStatus.DRAFT,
                    "sm1@example.com", "+910000000101", new BigDecimal("699.00"),
                    fixedNow.minus(2, ChronoUnit.MINUTES), fixedNow.plus(13, ChronoUnit.MINUTES), true
            ));
            bookingIds.add(bHeld.getId());

            Booking bConf = bookingRepository.saveAndFlush(new Booking(
                    "RV-SM-2", "2".repeat(64), schedule, BookingStatus.CONFIRMED,
                    "sm2@example.com", "+910000000102", new BigDecimal("699.00"),
                    fixedNow.minus(2, ChronoUnit.HOURS), fixedNow.minus(1, ChronoUnit.HOURS), true
            ));
            bookingIds.add(bConf.getId());

            Booking bExp = bookingRepository.saveAndFlush(new Booking(
                    "RV-SM-3", "3".repeat(64), schedule, BookingStatus.DRAFT,
                    "sm3@example.com", "+910000000103", new BigDecimal("699.00"),
                    fixedNow.minus(15, ChronoUnit.MINUTES), fixedNow, true
            ));
            bookingIds.add(bExp.getId());

            Booking bCanc = bookingRepository.saveAndFlush(new Booking(
                    "RV-SM-4", "4".repeat(64), schedule, BookingStatus.CANCELLED,
                    "sm4@example.com", "+910000000104", new BigDecimal("699.00"),
                    fixedNow.minus(5, ChronoUnit.MINUTES), fixedNow.plus(10, ChronoUnit.MINUTES), true
            ));
            bookingIds.add(bCanc.getId());

            BookingPassenger p1 = passengerRepository.saveAndFlush(new BookingPassenger(bHeld, "P1", 25, PassengerGender.MALE));
            BookingPassenger p2 = passengerRepository.saveAndFlush(new BookingPassenger(bConf, "P2", 26, PassengerGender.FEMALE));
            BookingPassenger p3 = passengerRepository.saveAndFlush(new BookingPassenger(bExp, "P3", 27, PassengerGender.OTHER));
            BookingPassenger p4 = passengerRepository.saveAndFlush(new BookingPassenger(bHeld, "P4", 28, PassengerGender.MALE));
            BookingPassenger p5 = passengerRepository.saveAndFlush(new BookingPassenger(bCanc, "P5", 29, PassengerGender.FEMALE));
            passengerIds.addAll(List.of(p1.getId(), p2.getId(), p3.getId(), p4.getId(), p5.getId()));

            bookingSeatIds.add(bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bHeld, schedule, bus, l1, p1, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            ).getId());
            bookingSeatIds.add(bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bConf, schedule, bus, l2, p2, new BigDecimal("699.00"), SeatAllocationStatus.CONFIRMED)
            ).getId());
            bookingSeatIds.add(bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bExp, schedule, bus, l3, p3, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            ).getId());
            bookingSeatIds.add(bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bHeld, schedule, bus, l4, p4, new BigDecimal("699.00"), SeatAllocationStatus.RELEASED)
            ).getId());
            bookingSeatIds.add(bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bCanc, schedule, bus, u1, p5, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            ).getId());

            SeatAvailabilityService service =
                    new SeatAvailabilityService(scheduleRepository, seatRepository, bookingSeatRepository, fixedClock);
            SeatMapResponse response = service.getSeatMap(schedule.getId());

            assertThat(response.timezone()).isEqualTo("Asia/Kolkata");
            assertThat(response.totalSeats()).isEqualTo(8);
            assertThat(response.availableSeats()).isEqualTo(6);
            assertThat(response.heldSeats()).isEqualTo(1);
            assertThat(response.bookedSeats()).isEqualTo(1);
            assertThat(response.seats()).hasSize(8);
            assertThat(response.seats()).extracting(SeatMapItemDto::seatCode)
                    .containsExactly("L1", "L2", "L3", "L4", "U1", "U2", "U3", "U4");
            assertThat(response.seats()).extracting(SeatMapItemDto::status)
                    .containsExactly(
                            SeatAvailabilityStatus.HELD,
                            SeatAvailabilityStatus.BOOKED,
                            SeatAvailabilityStatus.AVAILABLE,
                            SeatAvailabilityStatus.AVAILABLE,
                            SeatAvailabilityStatus.AVAILABLE,
                            SeatAvailabilityStatus.AVAILABLE,
                            SeatAvailabilityStatus.AVAILABLE,
                            SeatAvailabilityStatus.AVAILABLE
                    );
        } finally {
            if (!bookingSeatIds.isEmpty()) {
                bookingSeatRepository.deleteAllById(bookingSeatIds);
                bookingSeatRepository.flush();
            }
            if (!passengerIds.isEmpty()) {
                passengerRepository.deleteAllById(passengerIds);
                passengerRepository.flush();
            }
            if (!bookingIds.isEmpty()) {
                bookingRepository.deleteAllById(bookingIds);
                bookingRepository.flush();
            }
            if (schedule != null) {
                scheduleRepository.deleteById(schedule.getId());
                scheduleRepository.flush();
            }
        }
    }

    @Test
    void bookingDraftPersistsReconcilesStaleHoldsAndPreservesConfirmedOnMySql84() {
        Instant fixedNow = Instant.parse("2027-01-20T10:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);

        BusRoute route = routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM").orElseThrow();
        Bus bus = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        Seat l1 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L1").orElseThrow();
        Seat l2 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L2").orElseThrow();
        Seat l3 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L3").orElseThrow();
        Seat l4 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L4").orElseThrow();

        BusSchedule schedule = null;
        Set<Long> beforeBookingIds = bookingRepository.findAll().stream().map(Booking::getId).collect(Collectors.toSet());

        try {
            schedule = scheduleRepository.saveAndFlush(new BusSchedule(
                    route, bus, LocalDate.of(2027, 3, 10),
                    Instant.parse("2027-03-10T01:30:00Z"),
                    Instant.parse("2027-03-10T05:00:00Z"),
                    new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
            ));
            final Long scheduleId = schedule.getId();

            Booking bExp = bookingRepository.saveAndFlush(new Booking(
                    "RV-3D-EXP", "a".repeat(64), schedule, BookingStatus.DRAFT,
                    "e@example.com", "+910000000301", new BigDecimal("699.00"),
                    fixedNow.minus(15, ChronoUnit.MINUTES), fixedNow, true
            ));
            Booking bCanc = bookingRepository.saveAndFlush(new Booking(
                    "RV-3D-CAN", "b".repeat(64), schedule, BookingStatus.CANCELLED,
                    "c@example.com", "+910000000302", new BigDecimal("699.00"),
                    fixedNow.minus(10, ChronoUnit.MINUTES), fixedNow.plus(5, ChronoUnit.MINUTES), true
            ));
            Booking bConf = bookingRepository.saveAndFlush(new Booking(
                    "RV-3D-CNF", "c".repeat(64), schedule, BookingStatus.CONFIRMED,
                    "f@example.com", "+910000000303", new BigDecimal("699.00"),
                    fixedNow.minus(2, ChronoUnit.HOURS), fixedNow.minus(1, ChronoUnit.HOURS), true
            ));

            BookingPassenger pExp = passengerRepository.saveAndFlush(new BookingPassenger(bExp, "Old Exp", 25, PassengerGender.MALE));
            BookingPassenger pCanc = passengerRepository.saveAndFlush(new BookingPassenger(bCanc, "Old Canc", 26, PassengerGender.FEMALE));
            BookingPassenger pCancConf = passengerRepository.saveAndFlush(new BookingPassenger(bCanc, "Old Canc Conf", 27, PassengerGender.MALE));
            BookingPassenger pConf = passengerRepository.saveAndFlush(new BookingPassenger(bConf, "Valid Conf", 30, PassengerGender.OTHER));

            BookingSeat bsExp = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bExp, schedule, bus, l1, pExp, new BigDecimal("699.00"), SeatAllocationStatus.HELD));
            BookingSeat bsCanc = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bCanc, schedule, bus, l2, pCanc, new BigDecimal("699.00"), SeatAllocationStatus.HELD));
            BookingSeat bsCancConf = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bCanc, schedule, bus, l4, pCancConf, new BigDecimal("699.00"), SeatAllocationStatus.CONFIRMED));
            BookingSeat bsConf = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bConf, schedule, bus, l3, pConf, new BigDecimal("699.00"), SeatAllocationStatus.CONFIRMED));

            SeatAvailabilityService seatService =
                    new SeatAvailabilityService(scheduleRepository, seatRepository, bookingSeatRepository, fixedClock);
            // Seat map considers CANCELLED+CONFIRMED seat L4 AVAILABLE prior to reconciliation
            SeatMapResponse beforeMap = seatService.getSeatMap(scheduleId);
            assertThat(beforeMap.availableSeats()).isEqualTo(7);
            assertThat(beforeMap.bookedSeats()).isEqualTo(1);

            BookingDraftAttemptService fixedAttemptService = new BookingDraftAttemptService(
                    scheduleRepository, seatRepository, bookingRepository, passengerRepository,
                    bookingSeatRepository, paymentRepository, bookingTokenService, entityManager, appProperties,
                    fixedClock, Duration.ofMinutes(15)
            );
            TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);

            // Reconcile expired L1, cancelled+HELD L2, and cancelled+CONFIRMED L4 in one atomic transaction
            BookingDraftService.DraftCreationResult created = txTemplate.execute(status ->
                    fixedAttemptService.createDraftAttempt(new CreateBookingDraftRequest(
                            scheduleId, "new@example.com", "+919111111111",
                            List.of(
                                    new PassengerSeatRequest(l1.getId(), "New One", 28, PassengerGender.FEMALE),
                                    new PassengerSeatRequest(l2.getId(), "New Two", 31, PassengerGender.MALE),
                                    new PassengerSeatRequest(l4.getId(), "New Three", 29, PassengerGender.FEMALE)
                            )
                    ))
            );
            assertThat(created).isNotNull();
            assertThat(created.plaintextToken()).hasSize(43);
            assertThat(created.response().status()).isEqualTo(BookingStatus.DRAFT);
            assertThat(created.response().expiresAtUtc()).isEqualTo(fixedNow.plus(15, ChronoUnit.MINUTES));
            assertThat(created.response().totalAmountInr()).isEqualByComparingTo("2097.00");

            String expectedHash = bookingTokenService.sha256Hex(created.plaintextToken());
            Booking persisted = bookingRepository.findByAccessTokenHash(expectedHash).orElseThrow();
            assertThat(persisted.getAccessTokenHash()).isEqualTo(expectedHash).isNotEqualTo(created.plaintextToken());

            // Verify raw MySQL active_flag flipped to NULL on ALL reconciled rows (including CANCELLED+CONFIRMED), stayed 1 on CONFIRMED
            entityManager.clear();
            assertThat(bookingRepository.findById(bExp.getId()).orElseThrow().getStatus())
                    .isEqualTo(BookingStatus.EXPIRED);
            assertThat(jdbcTemplate.queryForObject("SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bsExp.getId()))
                    .isNull();
            assertThat(jdbcTemplate.queryForObject("SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bsCanc.getId()))
                    .isNull();
            assertThat(jdbcTemplate.queryForObject("SELECT allocation_status FROM booking_seats WHERE id = ?", String.class, bsCancConf.getId()))
                    .isEqualTo("RELEASED");
            assertThat(jdbcTemplate.queryForObject("SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bsCancConf.getId()))
                    .isNull();
            assertThat(jdbcTemplate.queryForObject("SELECT allocation_status FROM booking_seats WHERE id = ?", String.class, bsConf.getId()))
                    .isEqualTo("CONFIRMED");
            assertThat(jdbcTemplate.queryForObject("SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bsConf.getId()))
                    .isEqualTo((byte) 1);

            // Confirmed seat L3 cannot be held
            assertThatThrownBy(() -> txTemplate.execute(status ->
                    fixedAttemptService.createDraftAttempt(new CreateBookingDraftRequest(
                            scheduleId, "x@example.com", "+919222222222",
                            List.of(new PassengerSeatRequest(l3.getId(), "Conflict", 29, PassengerGender.MALE))
                    ))
            )).isInstanceOf(ConflictException.class)
                    .hasMessageContaining("L3");

            // Seat map confirms L1, L2, L4 = HELD, L3 = BOOKED, rest AVAILABLE
            SeatMapResponse map = seatService.getSeatMap(scheduleId);
            assertThat(map.totalSeats()).isEqualTo(8);
            assertThat(map.availableSeats()).isEqualTo(4);
            assertThat(map.heldSeats()).isEqualTo(3);
            assertThat(map.bookedSeats()).isEqualTo(1);
        } finally {
            cleanupBookingsSince(beforeBookingIds, schedule);
        }
    }

    @Test
    void concurrentSeatHoldRequestsAllowExactlyOneWinnerOnMySql84() throws Exception {
        BusRoute route = routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM").orElseThrow();
        Bus bus = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        Seat targetSeat = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L1").orElseThrow();

        LocalDate futureDate = LocalDate.now(TimeConfig.TRAVEL_ZONE).plusDays(30);
        Instant depUtc = futureDate.atTime(9, 0).atZone(TimeConfig.TRAVEL_ZONE).toInstant();
        Instant arrUtc = depUtc.plus(Duration.ofMinutes(210));

        BusSchedule schedule = null;
        Set<Long> beforeBookingIds = bookingRepository.findAll().stream().map(Booking::getId).collect(Collectors.toSet());
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            schedule = scheduleRepository.saveAndFlush(new BusSchedule(
                    route, bus, futureDate, depUtc, arrUtc,
                    new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
            ));
            final Long scheduleId = schedule.getId();

            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger wins = new AtomicInteger();
            AtomicInteger conflicts = new AtomicInteger();

            Runnable attempt = () -> {
                ready.countDown();
                try {
                    go.await(5, TimeUnit.SECONDS);
                    bookingDraftService.createDraft(new CreateBookingDraftRequest(
                            scheduleId,
                            Thread.currentThread().getName() + "@example.com",
                            "+919333333333",
                            List.of(new PassengerSeatRequest(targetSeat.getId(), "Concurrent Rider", 28, PassengerGender.MALE))
                    ));
                    wins.incrementAndGet();
                } catch (ConflictException | DataIntegrityViolationException | PessimisticLockingFailureException ex) {
                    conflicts.incrementAndGet();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(ex);
                }
            };

            Future<?> f1 = executor.submit(attempt);
            Future<?> f2 = executor.submit(attempt);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            f1.get(15, TimeUnit.SECONDS);
            f2.get(15, TimeUnit.SECONDS);

            assertThat(wins.get()).isEqualTo(1);
            assertThat(conflicts.get()).isEqualTo(1);

            Integer activeRows = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM booking_seats WHERE schedule_id = ? AND seat_id = ? AND active_flag = 1",
                    Integer.class, scheduleId, targetSeat.getId()
            );
            assertThat(activeRows).isEqualTo(1);
        } finally {
            executor.shutdownNow();
            cleanupBookingsSince(beforeBookingIds, schedule);
        }
    }

    @Test
    void bookingRetrievalLoadsActiveDraftMasksPiiAndNeverMutatesOnMySql84() {
        Instant fixedNow = Instant.parse("2027-01-20T10:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);

        BusRoute route = routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM").orElseThrow();
        Bus bus = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        Seat l1 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L1").orElseThrow();
        Seat l2 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L2").orElseThrow();
        Seat l3 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L3").orElseThrow();
        Seat l4 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L4").orElseThrow();

        BusSchedule schedule = null;
        Set<Long> beforeBookingIds = bookingRepository.findAll().stream().map(Booking::getId).collect(Collectors.toSet());

        try {
            schedule = scheduleRepository.saveAndFlush(new BusSchedule(
                    route, bus, LocalDate.of(2027, 4, 1),
                    Instant.parse("2027-04-01T01:30:00Z"),
                    Instant.parse("2027-04-01T05:00:00Z"),
                    new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
            ));

            String activeToken = bookingTokenService.generateAccessToken();
            Booking active = bookingRepository.saveAndFlush(new Booking(
                    "RV-3E-ACT", bookingTokenService.sha256Hex(activeToken), schedule, BookingStatus.DRAFT,
                    "asha.mysql@example.com", "+919876501234", new BigDecimal("1398.00"),
                    fixedNow, fixedNow.plus(15, ChronoUnit.MINUTES), true
            ));
            BookingPassenger p1 = passengerRepository.saveAndFlush(new BookingPassenger(active, "Asha MySQL", 29, PassengerGender.FEMALE));
            BookingPassenger p2 = passengerRepository.saveAndFlush(new BookingPassenger(active, "Rohan MySQL", 31, PassengerGender.MALE));
            bookingSeatRepository.saveAndFlush(new BookingSeat(active, schedule, bus, l1, p1, new BigDecimal("699.00"), SeatAllocationStatus.HELD));
            bookingSeatRepository.saveAndFlush(new BookingSeat(active, schedule, bus, l2, p2, new BigDecimal("699.00"), SeatAllocationStatus.HELD));

            String expiredToken = bookingTokenService.generateAccessToken();
            Booking expDraft = bookingRepository.saveAndFlush(new Booking(
                    "RV-3E-EXP", bookingTokenService.sha256Hex(expiredToken), schedule, BookingStatus.DRAFT,
                    "exp@example.com", "+919000000001", new BigDecimal("699.00"),
                    fixedNow.minus(15, ChronoUnit.MINUTES), fixedNow, true
            ));
            BookingPassenger pExp = passengerRepository.saveAndFlush(new BookingPassenger(expDraft, "Exp MySQL", 25, PassengerGender.OTHER));
            BookingSeat bsExp = bookingSeatRepository.saveAndFlush(new BookingSeat(expDraft, schedule, bus, l3, pExp, new BigDecimal("699.00"), SeatAllocationStatus.HELD));

            String cancelledToken = bookingTokenService.generateAccessToken();
            Booking cancelled = bookingRepository.saveAndFlush(new Booking(
                    "RV-3E-CAN", bookingTokenService.sha256Hex(cancelledToken), schedule, BookingStatus.CANCELLED,
                    "can@example.com", "+919000000002", new BigDecimal("699.00"),
                    fixedNow.minus(10, ChronoUnit.MINUTES), fixedNow.plus(5, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pCan = passengerRepository.saveAndFlush(new BookingPassenger(cancelled, "Can MySQL", 26, PassengerGender.MALE));
            bookingSeatRepository.saveAndFlush(new BookingSeat(cancelled, schedule, bus, l4, pCan, new BigDecimal("699.00"), SeatAllocationStatus.RELEASED));

            // Clear persistence context to prove eager fetch avoids LazyInitializationException on MySQL 8.4
            entityManager.clear();

            BookingRetrievalService retrievalService = new BookingRetrievalService(
                    bookingRepository, bookingSeatRepository, bookingTokenService, appProperties, fixedClock
            );

            TransactionTemplate readOnlyTx = new TransactionTemplate(transactionManager);
            readOnlyTx.setReadOnly(true);

            BookingDraftDetailsResponse details = readOnlyTx.execute(
                    s -> retrievalService.getCurrentDraft(activeToken)
            );
            assertThat(details).isNotNull();
            assertThat(details.displayCode()).isEqualTo("RV-3E-ACT");
            assertThat(details.status()).isEqualTo(BookingStatus.DRAFT);
            assertThat(details.contactEmailMasked()).isEqualTo("a***@example.com");
            assertThat(details.contactPhoneMasked()).isEqualTo("******1234");
            assertThat(details.holdDurationSeconds()).isEqualTo(900L);
            assertThat(details.seats()).extracting(BookingDraftDetailsSeatDto::seatCode).containsExactly("L1", "L2");
            assertThat(details.seats()).extracting(BookingDraftDetailsSeatDto::passengerName)
                    .containsExactly("Asha MySQL", "Rohan MySQL");

            // Expired draft boundary -> 410 BOOKING_DRAFT_EXPIRED and ZERO DB mutation
            assertThatThrownBy(() -> readOnlyTx.execute(s -> retrievalService.getCurrentDraft(expiredToken)))
                    .isInstanceOf(GoneException.class)
                    .satisfies(ex -> assertThat(((GoneException) ex).getCode()).isEqualTo("BOOKING_DRAFT_EXPIRED"));
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, expDraft.getId()))
                    .isEqualTo("DRAFT");
            assertThat(jdbcTemplate.queryForObject("SELECT allocation_status FROM booking_seats WHERE id = ?", String.class, bsExp.getId()))
                    .isEqualTo("HELD");

            // Cancelled -> 409 BOOKING_CANCELLED
            assertThatThrownBy(() -> readOnlyTx.execute(s -> retrievalService.getCurrentDraft(cancelledToken)))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(ex -> assertThat(((ConflictException) ex).getCode()).isEqualTo("BOOKING_CANCELLED"));

            // Unknown valid token -> 404 BOOKING_NOT_FOUND
            String unknown = bookingTokenService.generateAccessToken();
            assertThatThrownBy(() -> readOnlyTx.execute(s -> retrievalService.getCurrentDraft(unknown)))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .satisfies(ex -> assertThat(((ResourceNotFoundException) ex).getCode()).isEqualTo("BOOKING_NOT_FOUND"));
        } finally {
            cleanupBookingsSince(beforeBookingIds, schedule);
        }
    }

    @Autowired
    private BookingExpirySweepBatchService expirySweepBatchService;

    @Test
    void expirySweepExpiresDraftsClearsActiveFlagAndSkipsLockedScheduleOnMySql84() throws Exception {
        Instant fixedNow = Instant.parse("2027-02-01T10:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);

        BusRoute route = routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM").orElseThrow();
        Bus bus = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        Seat l1 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L1").orElseThrow();
        Seat l2 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L2").orElseThrow();
        Seat l3 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L3").orElseThrow();

        BusSchedule schedule = null;
        Set<Long> beforeBookingIds = bookingRepository.findAll().stream().map(Booking::getId).collect(Collectors.toSet());
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            schedule = scheduleRepository.saveAndFlush(new BusSchedule(
                    route, bus, LocalDate.of(2027, 5, 1),
                    Instant.parse("2027-05-01T01:30:00Z"),
                    Instant.parse("2027-05-01T05:00:00Z"),
                    new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
            ));
            Long scheduleId = schedule.getId();

            Booking expiredDraft = bookingRepository.saveAndFlush(new Booking(
                    "RV-3F-EXP", bookingTokenService.sha256Hex(bookingTokenService.generateAccessToken()),
                    schedule, BookingStatus.DRAFT, "exp@example.com", "+919000000101",
                    new BigDecimal("699.00"), fixedNow.minus(20, ChronoUnit.MINUTES),
                    fixedNow.minus(5, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pExp = passengerRepository.saveAndFlush(
                    new BookingPassenger(expiredDraft, "Expired Rider", 29, PassengerGender.MALE)
            );
            BookingSeat bsExp = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(expiredDraft, schedule, bus, l1, pExp, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            );

            Booking activeDraft = bookingRepository.saveAndFlush(new Booking(
                    "RV-3F-ACT", bookingTokenService.sha256Hex(bookingTokenService.generateAccessToken()),
                    schedule, BookingStatus.DRAFT, "act@example.com", "+919000000102",
                    new BigDecimal("699.00"), fixedNow.minus(5, ChronoUnit.MINUTES),
                    fixedNow.plus(10, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pAct = passengerRepository.saveAndFlush(
                    new BookingPassenger(activeDraft, "Active Rider", 30, PassengerGender.FEMALE)
            );
            BookingSeat bsAct = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(activeDraft, schedule, bus, l2, pAct, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            );

            Booking confirmed = bookingRepository.saveAndFlush(new Booking(
                    "RV-3F-CNF", bookingTokenService.sha256Hex(bookingTokenService.generateAccessToken()),
                    schedule, BookingStatus.CONFIRMED, "cnf@example.com", "+919000000103",
                    new BigDecimal("699.00"), fixedNow.minus(60, ChronoUnit.MINUTES),
                    fixedNow.minus(45, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pCnf = passengerRepository.saveAndFlush(
                    new BookingPassenger(confirmed, "Confirmed Rider", 31, PassengerGender.MALE)
            );
            BookingSeat bsCnf = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(confirmed, schedule, bus, l3, pCnf, new BigDecimal("699.00"), SeatAllocationStatus.CONFIRMED)
            );

            BookingExpirySweepService sweep = new BookingExpirySweepService(
                    bookingRepository,
                    expirySweepBatchService,
                    new BookingExpiryProperties(true, 60_000L, 0L, 50),
                    fixedClock
            );

            // 1. Prove FOR UPDATE SKIP LOCKED skips the schedule while another transaction holds its lock.
            CountDownLatch lockHeld = new CountDownLatch(1);
            CountDownLatch releaseLock = new CountDownLatch(1);
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            Future<?> locker = executor.submit(() -> tx.executeWithoutResult(status -> {
                scheduleRepository.findByIdForUpdate(scheduleId).orElseThrow();
                lockHeld.countDown();
                try {
                    assertThat(releaseLock.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }));

            assertThat(lockHeld.await(5, TimeUnit.SECONDS)).isTrue();
            BookingExpirySweepService.SweepResult skippedResult = sweep.sweepExpiredDrafts();
            assertThat(skippedResult.skippedSchedules()).isEqualTo(1);
            assertThat(skippedResult.expiredBookings()).isZero();
            releaseLock.countDown();
            locker.get(10, TimeUnit.SECONDS);

            // 2. Once unlocked, sweep expires ONLY the expired draft and clears MySQL active_flag to NULL.
            BookingExpirySweepService.SweepResult sweepResult = sweep.sweepExpiredDrafts();
            assertThat(sweepResult.expiredBookings()).isEqualTo(1);
            assertThat(sweepResult.expiredAllocations()).isEqualTo(1);
            assertThat(sweepResult.skippedSchedules()).isZero();

            assertThat(jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, expiredDraft.getId()))
                    .isEqualTo("EXPIRED");
            assertThat(jdbcTemplate.queryForObject("SELECT allocation_status FROM booking_seats WHERE id = ?", String.class, bsExp.getId()))
                    .isEqualTo("EXPIRED");
            assertThat(jdbcTemplate.queryForObject("SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bsExp.getId()))
                    .isNull();

            // 3. Active draft and confirmed booking remain untouched with active_flag = 1.
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, activeDraft.getId()))
                    .isEqualTo("DRAFT");
            assertThat(jdbcTemplate.queryForObject("SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bsAct.getId()))
                    .isEqualTo((byte) 1);
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, confirmed.getId()))
                    .isEqualTo("CONFIRMED");
            assertThat(jdbcTemplate.queryForObject("SELECT allocation_status FROM booking_seats WHERE id = ?", String.class, bsCnf.getId()))
                    .isEqualTo("CONFIRMED");
            assertThat(jdbcTemplate.queryForObject("SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, bsCnf.getId()))
                    .isEqualTo((byte) 1);

            // 4. Repeat sweep is idempotent.
            BookingExpirySweepService.SweepResult secondRun = sweep.sweepExpiredDrafts();
            assertThat(secondRun.expiredBookings()).isZero();
            assertThat(secondRun.expiredAllocations()).isZero();
        } finally {
            executor.shutdownNow();
            cleanupBookingsSince(beforeBookingIds, schedule);
        }
    }

    @Autowired
    private BookingConfirmationService bookingConfirmationService;

    @Autowired
    private PaymentEventReceiptService paymentEventReceiptService;

    @Test
    void paymentSchemaConstraintsLateCaptureAndConcurrentConfirmationOnMySql84() throws Exception {
        Instant fixedNow = Instant.parse("2027-02-10T10:00:00Z");

        BusRoute route = routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM").orElseThrow();
        Bus bus = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        Seat l1 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L1").orElseThrow();
        Seat l2 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L2").orElseThrow();

        BusSchedule schedule = null;
        Set<Long> beforeBookingIds = bookingRepository.findAll().stream().map(Booking::getId).collect(Collectors.toSet());
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            schedule = scheduleRepository.saveAndFlush(new BusSchedule(
                    route, bus, LocalDate.of(2027, 5, 10),
                    Instant.parse("2027-05-10T01:30:00Z"),
                    Instant.parse("2027-05-10T05:00:00Z"),
                    new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
            ));
            Long scheduleId = schedule.getId();

            // 1. Booking A + valid active payment (check amount_paise consistency & active_attempt_flag uniqueness)
            Booking bookingA = bookingRepository.saveAndFlush(new Booking(
                    "RV-3H-A", bookingTokenService.sha256Hex(bookingTokenService.generateAccessToken()),
                    schedule, BookingStatus.DRAFT, "a@example.com", "+919000000201",
                    new BigDecimal("699.00"), fixedNow, fixedNow.plus(15, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pA = passengerRepository.saveAndFlush(
                    new BookingPassenger(bookingA, "Rider A", 28, PassengerGender.FEMALE)
            );
            bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bookingA, schedule, bus, l1, pA, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            );

            Payment payA = paymentRepository.saveAndFlush(new Payment(
                    "PAY-MYSQL-TEST-0001", bookingA, "SIMULATED", "idem-mysql-1", "a".repeat(64),
                    new BigDecimal("699.00"), 69_900L, "INR", PaymentStatus.PENDING, fixedNow, true
            ));
            payA.setProviderOrderId("SIM_ORD_MYSQL_1");
            paymentRepository.saveAndFlush(payA);

            assertThat(jdbcTemplate.queryForObject(
                    "SELECT active_attempt_flag FROM payments WHERE id = ?", Byte.class, payA.getId()))
                    .isEqualTo((byte) 1);

            // Second active payment for same booking rejected by uk_payments_booking_active
            assertThatThrownBy(() -> paymentRepository.saveAndFlush(new Payment(
                    "PAY-MYSQL-TEST-0002", bookingA, "SIMULATED", "idem-mysql-2", "b".repeat(64),
                    new BigDecimal("699.00"), 69_900L, "INR", PaymentStatus.INITIATED, fixedNow, true
            ))).isInstanceOf(DataIntegrityViolationException.class);

            // Mismatched amount_paise vs amount_inr rejected by chk_payments_amount_consistency (MySQL error 3819)
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "INSERT INTO payments (payment_ref, booking_id, provider, idempotency_key, request_fingerprint, amount_inr, amount_paise, currency, status, created_at_utc, updated_at_utc, is_sample) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    "PAY-MYSQL-BADAMT", bookingA.getId(), "SIMULATED", "idem-bad", "c".repeat(64),
                    new BigDecimal("699.00"), 100L, "INR", "FAILED", fixedNow, fixedNow, true
            )).isInstanceOf(UncategorizedSQLException.class)
                    .satisfies(ex -> {
                        UncategorizedSQLException sqlEx = (UncategorizedSQLException) ex;
                        assertThat(sqlEx.getSQLException().getErrorCode()).isEqualTo(3819);
                        assertThat(sqlEx.getMessage()).contains("chk_payments_amount_consistency");
                    });

            // 2. Concurrent confirmation of the same event serializes on bus_schedules lock FIRST
            PaymentEvent eventA = paymentEventRepository.saveAndFlush(new PaymentEvent(
                    "SIMULATED", "evt-mysql-conc-1", payA.getPaymentRef(), payA.getProviderOrderId(),
                    "SIM_PAY_MYSQL_1", "CAPTURED", "d".repeat(64), PaymentEventProcessingStatus.RECEIVED, fixedNow
            ));
            VerifiedWebhookEvent verifiedA = new VerifiedWebhookEvent(
                    "SIMULATED", "evt-mysql-conc-1", ProviderEventType.CAPTURED,
                    payA.getPaymentRef(), payA.getProviderOrderId(), "SIM_PAY_MYSQL_1", 69_900L, "INR", fixedNow
            );

            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger confirmedCount = new AtomicInteger();
            AtomicInteger noopCount = new AtomicInteger();
            Runnable worker = () -> {
                ready.countDown();
                try {
                    assertThat(go.await(5, TimeUnit.SECONDS)).isTrue();
                    BookingConfirmationService.ConfirmationResult res = bookingConfirmationService.processVerifiedEvent(
                            eventA.getId(), scheduleId, payA.getId(), verifiedA
                    );
                    if (res == BookingConfirmationService.ConfirmationResult.CONFIRMED) {
                        confirmedCount.incrementAndGet();
                    } else if (res == BookingConfirmationService.ConfirmationResult.NOOP_ALREADY_PROCESSED) {
                        noopCount.incrementAndGet();
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            };
            Future<?> f1 = executor.submit(worker);
            Future<?> f2 = executor.submit(worker);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            f1.get(15, TimeUnit.SECONDS);
            f2.get(15, TimeUnit.SECONDS);

            assertThat(confirmedCount.get()).isEqualTo(1);
            assertThat(noopCount.get()).isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingA.getId()))
                    .isEqualTo("CONFIRMED");
            assertThat(jdbcTemplate.queryForObject("SELECT processing_status FROM payment_events WHERE id = ?", String.class, eventA.getId()))
                    .isEqualTo("PROCESSED");

            // 3. Duplicate (provider, provider_event_id) rejected by uk_pevents_provider_event
            assertThatThrownBy(() -> paymentEventRepository.saveAndFlush(new PaymentEvent(
                    "SIMULATED", "evt-mysql-conc-1", payA.getPaymentRef(), payA.getProviderOrderId(),
                    "SIM_PAY_MYSQL_1", "CAPTURED", "d".repeat(64), PaymentEventProcessingStatus.RECEIVED, fixedNow
            ))).isInstanceOf(DataIntegrityViolationException.class);

            // 4. Late capture after expiry & seat rebooked by B -> REFUND_PENDING (never steals seat)
            Booking expiredB1 = bookingRepository.saveAndFlush(new Booking(
                    "RV-3H-B1", bookingTokenService.sha256Hex(bookingTokenService.generateAccessToken()),
                    schedule, BookingStatus.EXPIRED, "b1@example.com", "+919000000202",
                    new BigDecimal("699.00"), fixedNow.minus(30, ChronoUnit.MINUTES),
                    fixedNow.minus(15, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pB1 = passengerRepository.saveAndFlush(
                    new BookingPassenger(expiredB1, "Rider B1", 30, PassengerGender.MALE)
            );
            bookingSeatRepository.saveAndFlush(
                    new BookingSeat(expiredB1, schedule, bus, l2, pB1, new BigDecimal("699.00"), SeatAllocationStatus.EXPIRED)
            );
            Payment payB1 = paymentRepository.saveAndFlush(new Payment(
                    "PAY-MYSQL-LATE-B1", expiredB1, "SIMULATED", "idem-late-b1", "e".repeat(64),
                    new BigDecimal("699.00"), 69_900L, "INR", PaymentStatus.CANCELLED, fixedNow.minus(25, ChronoUnit.MINUTES), true
            ));
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT active_attempt_flag FROM payments WHERE id = ?", Byte.class, payB1.getId()))
                    .isNull();

            Booking activeB2 = bookingRepository.saveAndFlush(new Booking(
                    "RV-3H-B2", bookingTokenService.sha256Hex(bookingTokenService.generateAccessToken()),
                    schedule, BookingStatus.DRAFT, "b2@example.com", "+919000000203",
                    new BigDecimal("699.00"), fixedNow, fixedNow.plus(15, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pB2 = passengerRepository.saveAndFlush(
                    new BookingPassenger(activeB2, "Rider B2", 29, PassengerGender.FEMALE)
            );
            BookingSeat seatB2 = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(activeB2, schedule, bus, l2, pB2, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            );

            PaymentEvent lateEvt = paymentEventRepository.saveAndFlush(new PaymentEvent(
                    "SIMULATED", "evt-mysql-late-b1", payB1.getPaymentRef(), null, "SIM_PAY_LATE_B1",
                    "CAPTURED", "f".repeat(64), PaymentEventProcessingStatus.RECEIVED, fixedNow
            ));
            BookingConfirmationService.ConfirmationResult lateRes = bookingConfirmationService.processVerifiedEvent(
                    lateEvt.getId(), scheduleId, payB1.getId(),
                    new VerifiedWebhookEvent("SIMULATED", "evt-mysql-late-b1", ProviderEventType.CAPTURED,
                            payB1.getPaymentRef(), null, "SIM_PAY_LATE_B1", 69_900L, "INR", fixedNow)
            );

            assertThat(lateRes).isEqualTo(BookingConfirmationService.ConfirmationResult.MARKED_REFUND_PENDING);
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM payments WHERE id = ?", String.class, payB1.getId()))
                    .isEqualTo("REFUND_PENDING");
            assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM payments WHERE id = ?", String.class, payB1.getId()))
                    .isEqualTo("CAPTURED_AFTER_HOLD_EXPIRY");
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, expiredB1.getId()))
                    .isEqualTo("EXPIRED");
            assertThat(jdbcTemplate.queryForObject("SELECT active_flag FROM booking_seats WHERE id = ?", Byte.class, seatB2.getId()))
                    .isEqualTo((byte) 1);
        } finally {
            executor.shutdownNow();
            cleanupBookingsSince(beforeBookingIds, schedule);
        }
    }

    @Test
    void webhookQuarantineAndConfirmationSerializeSafelyOnMySql84() throws Exception {
        Instant nowUtc = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        LocalDate futureDate = LocalDate.now(TimeConfig.TRAVEL_ZONE).plusDays(45);
        Instant depUtc = futureDate.atTime(9, 0).atZone(TimeConfig.TRAVEL_ZONE).toInstant();
        Instant arrUtc = depUtc.plus(Duration.ofMinutes(210));

        BusRoute route = routeRepository.findByOriginCity_CodeAndDestinationCity_Code("PNQ", "BOM").orElseThrow();
        Bus bus = busRepository.findByRegistrationCode("SAMPLE-BUS-001").orElseThrow();
        Seat l1 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L1").orElseThrow();
        Seat l2 = seatRepository.findByBus_IdAndSeatCode(bus.getId(), "L2").orElseThrow();

        BusSchedule schedule = null;
        Set<Long> beforeBookingIds = bookingRepository.findAll().stream().map(Booking::getId).collect(Collectors.toSet());
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            schedule = scheduleRepository.saveAndFlush(new BusSchedule(
                    route, bus, futureDate, depUtc, arrUtc,
                    new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
            ));
            Long scheduleId = schedule.getId();

            // --- Case A: Quarantine commits BEFORE paused original webhook enters Stage B ---
            Booking bookingA = bookingRepository.saveAndFlush(new Booking(
                    "RV-3H-QA", bookingTokenService.sha256Hex(bookingTokenService.generateAccessToken()),
                    schedule, BookingStatus.DRAFT, "qa@example.com", "+919000000301",
                    new BigDecimal("699.00"), nowUtc, nowUtc.plus(15, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pA = passengerRepository.saveAndFlush(
                    new BookingPassenger(bookingA, "Rider QA", 28, PassengerGender.FEMALE)
            );
            BookingSeat seatA = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bookingA, schedule, bus, l1, pA, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            );
            Payment payA = paymentRepository.saveAndFlush(new Payment(
                    "PAY-MYSQL-QA-01", bookingA, "SIMULATED", "idem-qa-1", "1".repeat(64),
                    new BigDecimal("699.00"), 69_900L, "INR", PaymentStatus.PENDING, nowUtc, true
            ));
            payA.setProviderOrderId("SIM_ORD_QA_1");
            paymentRepository.saveAndFlush(payA);

            VerifiedWebhookEvent capA = new VerifiedWebhookEvent(
                    "SIMULATED", "evt-mysql-qa-1", ProviderEventType.CAPTURED,
                    payA.getPaymentRef(), payA.getProviderOrderId(), "SIM_PAY_QA_1", 69_900L, "INR", nowUtc
            );
            PaymentEventReceiptService.ReceiptResult receiptA = paymentEventReceiptService.insertReceivedEvent(
                    capA, PaymentCryptoAndMoney.sha256Hex("original-captured-a")
            );

            CountDownLatch pausedBeforeStageB = new CountDownLatch(1);
            CountDownLatch resumeStageB = new CountDownLatch(1);

            Future<BookingConfirmationService.ConfirmationResult> originalFuture = executor.submit(() -> {
                pausedBeforeStageB.countDown();
                try {
                    assertThat(resumeStageB.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(ex);
                }
                return bookingConfirmationService.processVerifiedEvent(receiptA.eventId(), scheduleId, payA.getId(), capA);
            });

            assertThat(pausedBeforeStageB.await(5, TimeUnit.SECONDS)).isTrue();
            // Independent quarantine transaction wins while original is paused before Stage B.
            boolean quarantined = executor.submit(() -> paymentEventReceiptService.markNeedsReview(receiptA.eventId()))
                    .get(10, TimeUnit.SECONDS);
            assertThat(quarantined).isTrue();
            assertThat(jdbcTemplate.queryForObject("SELECT processing_status FROM payment_events WHERE id = ?",
                    String.class, receiptA.eventId())).isEqualTo("FAILED_NEEDS_REVIEW");

            resumeStageB.countDown();
            BookingConfirmationService.ConfirmationResult resA = originalFuture.get(10, TimeUnit.SECONDS);
            assertThat(resA).isEqualTo(BookingConfirmationService.ConfirmationResult.NEEDS_REVIEW);

            assertThat(jdbcTemplate.queryForObject("SELECT processing_status FROM payment_events WHERE id = ?",
                    String.class, receiptA.eventId())).isEqualTo("FAILED_NEEDS_REVIEW");
            assertThat(jdbcTemplate.queryForObject("SELECT payment_id FROM payment_events WHERE id = ?",
                    Long.class, receiptA.eventId())).isNull();
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM payments WHERE id = ?",
                    String.class, payA.getId())).isEqualTo("PENDING");
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?",
                    String.class, bookingA.getId())).isEqualTo("DRAFT");
            assertThat(jdbcTemplate.queryForObject("SELECT allocation_status FROM booking_seats WHERE id = ?",
                    String.class, seatA.getId())).isEqualTo("HELD");

            // --- Case B: Stage B holds schedule + event row locks and commits PROCESSED;
            //             concurrent quarantine waits on MySQL InnoDB row lock and cannot downgrade. ---
            Booking bookingB = bookingRepository.saveAndFlush(new Booking(
                    "RV-3H-QB", bookingTokenService.sha256Hex(bookingTokenService.generateAccessToken()),
                    schedule, BookingStatus.DRAFT, "qb@example.com", "+919000000302",
                    new BigDecimal("699.00"), nowUtc, nowUtc.plus(15, ChronoUnit.MINUTES), true
            ));
            BookingPassenger pB = passengerRepository.saveAndFlush(
                    new BookingPassenger(bookingB, "Rider QB", 30, PassengerGender.MALE)
            );
            BookingSeat seatB = bookingSeatRepository.saveAndFlush(
                    new BookingSeat(bookingB, schedule, bus, l2, pB, new BigDecimal("699.00"), SeatAllocationStatus.HELD)
            );
            Payment payB = paymentRepository.saveAndFlush(new Payment(
                    "PAY-MYSQL-QB-01", bookingB, "SIMULATED", "idem-qb-1", "2".repeat(64),
                    new BigDecimal("699.00"), 69_900L, "INR", PaymentStatus.PENDING, nowUtc, true
            ));
            payB.setProviderOrderId("SIM_ORD_QB_1");
            paymentRepository.saveAndFlush(payB);

            VerifiedWebhookEvent capB = new VerifiedWebhookEvent(
                    "SIMULATED", "evt-mysql-qb-1", ProviderEventType.CAPTURED,
                    payB.getPaymentRef(), payB.getProviderOrderId(), "SIM_PAY_QB_1", 69_900L, "INR", nowUtc
            );
            PaymentEventReceiptService.ReceiptResult receiptB = paymentEventReceiptService.insertReceivedEvent(
                    capB, PaymentCryptoAndMoney.sha256Hex("original-captured-b")
            );

            CountDownLatch stageBLocksHeld = new CountDownLatch(1);
            CountDownLatch allowStageBCommit = new CountDownLatch(1);
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);

            Future<?> stageBFuture = executor.submit(() -> tx.executeWithoutResult(status -> {
                scheduleRepository.findByIdForUpdate(scheduleId).orElseThrow();
                PaymentEvent lockedEvent = paymentEventRepository.findByIdForUpdate(receiptB.eventId()).orElseThrow();
                stageBLocksHeld.countDown();
                try {
                    assertThat(allowStageBCommit.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(ex);
                }
                Payment p = paymentRepository.findById(payB.getId()).orElseThrow();
                Booking b = bookingRepository.findById(bookingB.getId()).orElseThrow();
                BookingSeat bs = bookingSeatRepository.findById(seatB.getId()).orElseThrow();
                p.setStatus(PaymentStatus.CAPTURED, nowUtc);
                p.setCapturedAtUtc(nowUtc);
                b.setStatus(BookingStatus.CONFIRMED);
                bs.setAllocationStatus(SeatAllocationStatus.CONFIRMED);
                lockedEvent.setPayment(p);
                lockedEvent.markProcessed(PaymentEventProcessingStatus.PROCESSED, nowUtc);
                paymentRepository.saveAndFlush(p);
                bookingRepository.saveAndFlush(b);
                bookingSeatRepository.saveAndFlush(bs);
                paymentEventRepository.saveAndFlush(lockedEvent);
            }));

            assertThat(stageBLocksHeld.await(5, TimeUnit.SECONDS)).isTrue();
            Future<Boolean> quarantineFuture = executor.submit(
                    () -> paymentEventReceiptService.markNeedsReview(receiptB.eventId())
            );
            // Quarantine MUST wait behind Stage B's InnoDB row lock on payment_events.
            Thread.sleep(250L);
            assertThat(quarantineFuture.isDone()).isFalse();

            allowStageBCommit.countDown();
            stageBFuture.get(10, TimeUnit.SECONDS);
            assertThat(quarantineFuture.get(10, TimeUnit.SECONDS)).isFalse();

            assertThat(jdbcTemplate.queryForObject("SELECT processing_status FROM payment_events WHERE id = ?",
                    String.class, receiptB.eventId())).isEqualTo("PROCESSED");
            assertThat(jdbcTemplate.queryForObject("SELECT payment_id FROM payment_events WHERE id = ?",
                    Long.class, receiptB.eventId())).isEqualTo(payB.getId());
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM payments WHERE id = ?",
                    String.class, payB.getId())).isEqualTo("CAPTURED");
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?",
                    String.class, bookingB.getId())).isEqualTo("CONFIRMED");
            assertThat(jdbcTemplate.queryForObject("SELECT allocation_status FROM booking_seats WHERE id = ?",
                    String.class, seatB.getId())).isEqualTo("CONFIRMED");
        } finally {
            executor.shutdownNow();
            cleanupBookingsSince(beforeBookingIds, schedule);
        }
    }

    private void cleanupBookingsSince(Set<Long> beforeBookingIds, BusSchedule schedule) {
        try {
            List<Long> newBookingIds = bookingRepository.findAll().stream()
                    .map(Booking::getId)
                    .filter(id -> !beforeBookingIds.contains(id))
                    .toList();
            for (Long bookingId : newBookingIds) {
                jdbcTemplate.update(
                        "DELETE pe FROM payment_events pe LEFT JOIN payments p ON pe.payment_id = p.id WHERE p.booking_id = ? OR pe.payment_ref IN (SELECT payment_ref FROM payments WHERE booking_id = ?)",
                        bookingId, bookingId
                );
                jdbcTemplate.update("DELETE FROM payments WHERE booking_id = ?", bookingId);
                jdbcTemplate.update("DELETE FROM booking_seats WHERE booking_id = ?", bookingId);
                jdbcTemplate.update("DELETE FROM booking_passengers WHERE booking_id = ?", bookingId);
                jdbcTemplate.update("DELETE FROM bookings WHERE id = ?", bookingId);
            }
        } finally {
            if (schedule != null) {
                jdbcTemplate.update("DELETE FROM bus_schedules WHERE id = ?", schedule.getId());
            }
            entityManager.clear();
        }
    }
}
