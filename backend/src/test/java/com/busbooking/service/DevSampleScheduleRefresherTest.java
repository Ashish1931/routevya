package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.busbooking.dto.BusSearchResponse;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusOperator;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.City;
import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.repository.BusOperatorRepository;
import com.busbooking.repository.BusRepository;
import com.busbooking.repository.BusRouteRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.CityRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DevSampleScheduleRefresherTest {

    // 2027-01-05 19:00 UTC == 2027-01-06 00:30 IST (tests IST/UTC midnight boundary!)
    private static final Instant FIXED_NOW_UTC = Instant.parse("2027-01-05T19:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedTestClock() {
            return Clock.fixed(FIXED_NOW_UTC, ZoneOffset.UTC);
        }
    }

    @Autowired private ApplicationContext applicationContext;
    @Autowired private CityRepository cityRepository;
    @Autowired private BusOperatorRepository operatorRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private BusRouteRepository routeRepository;
    @Autowired private BusScheduleRepository scheduleRepository;
    @Autowired private AmenitiesParser amenitiesParser;
    @Autowired private Clock clock;

    private City pnq;
    private City bom;
    private City goi;
    private City blr;
    private BusOperator demoOp;
    private BusOperator westOp;
    private Bus bus1;
    private Bus bus2;
    private BusRoute pnqBom;
    private BusRoute bomPnq;
    private BusRoute pnqGoi;
    private BusRoute pnqBlr;

    @BeforeEach
    void setUpCatalog() {
        scheduleRepository.deleteAll();
        routeRepository.deleteAll();
        busRepository.deleteAll();
        operatorRepository.deleteAll();
        cityRepository.deleteAll();

        pnq = cityRepository.save(new City("PNQ", "Pune", "Maharashtra", true));
        bom = cityRepository.save(new City("BOM", "Mumbai", "Maharashtra", true));
        goi = cityRepository.save(new City("GOI", "Goa", "Goa", true));
        blr = cityRepository.save(new City("BLR", "Bengaluru", "Karnataka", true));

        demoOp = operatorRepository.save(new BusOperator("SAMPLE_OP_DEMO_EXP", "Routevya Demo Express", "Demo", true));
        westOp = operatorRepository.save(new BusOperator("SAMPLE_OP_WEST_COACH", "Sample Western Coach", "Demo", true));

        bus1 = busRepository.save(new Bus(
                demoOp, "SAMPLE-BUS-001", "Demo AC Sleeper Coach", BusType.AC_SLEEPER, 8, "[\"AC\"]", true
        ));
        bus2 = busRepository.save(new Bus(
                westOp, "SAMPLE-BUS-002", "Demo AC Seater Coach", BusType.AC_SEATER, 8, "[\"AC\"]", true
        ));

        pnqBom = routeRepository.save(new BusRoute(pnq, bom, 150, 210, true, true));
        bomPnq = routeRepository.save(new BusRoute(bom, pnq, 150, 210, true, true));
        pnqGoi = routeRepository.save(new BusRoute(pnq, goi, 450, 600, true, true));
        pnqBlr = routeRepository.save(new BusRoute(pnq, blr, 840, 900, true, true));
    }

    @Test
    void generatesFutureIstSchedulesWithUtcTimestampsAndIsIdempotent() {
        DevSampleScheduleRefresher refresher =
                new DevSampleScheduleRefresher(routeRepository, busRepository, scheduleRepository, clock, 3);

        int firstCreated = refresher.refreshUpcomingSchedules();
        int secondCreated = refresher.refreshUpcomingSchedules();

        // 5 templates * 3 days = 15 unique schedules on first run, 0 on rerun
        assertThat(firstCreated).isEqualTo(15);
        assertThat(secondCreated).isZero();

        List<BusSchedule> all = scheduleRepository.findAll();
        assertThat(all).hasSize(15);
        assertThat(all).allSatisfy(s -> {
            assertThat(s.isSample()).isTrue();
            assertThat(s.getStatus()).isEqualTo(ScheduleStatus.SCHEDULED);
            assertThat(s.getDepartureAtUtc()).isAfter(FIXED_NOW_UTC);
            // Must use IST date (2027-01-06 + 1..3), NOT UTC date (2027-01-05 + 1..3)
            assertThat(s.getServiceDate()).isBetween(LocalDate.of(2027, 1, 7), LocalDate.of(2027, 1, 9));
        });

        // Verify overnight PNQ->GOI on 2027-01-07 (22:00 IST = 16:30Z -> next day 08:00 IST = 02:30Z)
        BusSchedule overnight = all.stream()
                .filter(s -> s.getRoute().getId().equals(pnqGoi.getId())
                        && s.getServiceDate().equals(LocalDate.of(2027, 1, 7)))
                .findFirst()
                .orElseThrow();
        assertThat(overnight.getDepartureAtUtc()).isEqualTo(Instant.parse("2027-01-07T16:30:00Z"));
        assertThat(overnight.getArrivalAtUtc()).isEqualTo(Instant.parse("2027-01-08T02:30:00Z"));

        // Verify BusSearchService discovers refreshed future schedules across corridors
        BusSearchService searchService =
                new BusSearchService(scheduleRepository, cityRepository, amenitiesParser, clock);
        BusSearchResponse pnqBomRes = searchService.search(
                "PNQ", "BOM", LocalDate.of(2027, 1, 7), null, null, "fare_asc", 0, 20
        );
        assertThat(pnqBomRes.totalElements()).isEqualTo(2L);
        assertThat(pnqBomRes.results().get(0).baseFareInr()).isEqualByComparingTo("499.00");
        assertThat(pnqBomRes.results().get(0).isSample()).isTrue();
        assertThat(pnqBomRes.results().get(1).baseFareInr()).isEqualByComparingTo("699.00");
        assertThat(pnqBomRes.results().get(1).isSample()).isTrue();

        // Confirm all 4 seeded corridors have future departures
        assertThat(searchService.search("BOM", "PNQ", LocalDate.of(2027, 1, 7), null, null, null, 0, 20).totalElements())
                .isEqualTo(1L);
        assertThat(searchService.search("PNQ", "GOI", LocalDate.of(2027, 1, 7), null, null, null, 0, 20).totalElements())
                .isEqualTo(1L);
        assertThat(searchService.search("PNQ", "BLR", LocalDate.of(2027, 1, 7), null, null, null, 0, 20).totalElements())
                .isEqualTo(1L);
    }

    @Test
    void skipsNonSampleAndInactiveCatalogRecordsWithoutModifyingExistingRows() {
        scheduleRepository.deleteAll();
        routeRepository.delete(pnqBlr);
        routeRepository.save(new BusRoute(pnq, blr, 840, 900, true, false)); // non-sample route
        routeRepository.delete(bomPnq);
        routeRepository.save(new BusRoute(bom, pnq, 150, 210, false, true)); // inactive route

        // Seed a pre-existing custom schedule matching PNQ->BOM 07:00 IST on 2027-01-07
        BusSchedule existing = scheduleRepository.save(new BusSchedule(
                pnqBom, bus1, LocalDate.of(2027, 1, 7),
                Instant.parse("2027-01-07T01:30:00Z"),
                Instant.parse("2027-01-07T05:00:00Z"),
                new BigDecimal("777.00"), ScheduleStatus.SCHEDULED, true
        ));

        DevSampleScheduleRefresher refresher =
                new DevSampleScheduleRefresher(routeRepository, busRepository, scheduleRepository, clock, 1);

        int created = refresher.refreshUpcomingSchedules();
        // Only PNQ->BOM (bus2) and PNQ->GOI (bus1) should be inserted; existing bus1 PNQ->BOM untouched
        assertThat(created).isEqualTo(2);
        assertThat(scheduleRepository.findById(existing.getId()).orElseThrow().getBaseFareInr())
                .isEqualByComparingTo("777.00");
        assertThat(scheduleRepository.findAll()).hasSize(3);
    }

    @Test
    void skipsInactiveOriginAndDestinationCitiesWhilePopulatingOtherActiveCorridors() {
        // Test inactive destination city (BLR) -> PNQ->BLR skipped; other 4 templates created
        routeRepository.delete(pnqBlr);
        cityRepository.delete(blr);
        routeRepository.flush();
        cityRepository.flush();
        City inactiveBlr = cityRepository.saveAndFlush(new City("BLR", "Bengaluru", "Karnataka", false));
        BusRoute pnqInactiveBlr = routeRepository.saveAndFlush(new BusRoute(pnq, inactiveBlr, 840, 900, true, true));

        DevSampleScheduleRefresher refresher =
                new DevSampleScheduleRefresher(routeRepository, busRepository, scheduleRepository, clock, 1);

        int firstCreated = refresher.refreshUpcomingSchedules();
        assertThat(firstCreated).isEqualTo(4);
        assertThat(scheduleRepository.findAll())
                .noneMatch(s -> s.getRoute().getId().equals(pnqInactiveBlr.getId()));

        // Test inactive origin city (BOM) -> BOM->PNQ skipped AND PNQ->BOM skipped (BOM inactive)
        scheduleRepository.deleteAll();
        routeRepository.delete(pnqBom);
        routeRepository.delete(bomPnq);
        cityRepository.delete(bom);
        routeRepository.delete(pnqInactiveBlr);
        cityRepository.delete(inactiveBlr);
        scheduleRepository.flush();
        routeRepository.flush();
        cityRepository.flush();

        City inactiveBom = cityRepository.saveAndFlush(new City("BOM", "Mumbai", "Maharashtra", false));
        BusRoute pnqToInactiveBom = routeRepository.saveAndFlush(new BusRoute(pnq, inactiveBom, 150, 210, true, true));
        BusRoute inactiveBomToPnq = routeRepository.saveAndFlush(new BusRoute(inactiveBom, pnq, 150, 210, true, true));

        // Restore BLR as active so we verify active PNQ->GOI and PNQ->BLR still get schedules
        City activeBlr = cityRepository.saveAndFlush(new City("BLR", "Bengaluru", "Karnataka", true));
        BusRoute activePnqBlr = routeRepository.saveAndFlush(new BusRoute(pnq, activeBlr, 840, 900, true, true));

        int secondCreated = refresher.refreshUpcomingSchedules();
        assertThat(secondCreated).isEqualTo(2); // PNQ->GOI and PNQ->BLR only
        assertThat(scheduleRepository.findAll())
                .extracting(s -> s.getRoute().getId())
                .containsExactlyInAnyOrder(pnqGoi.getId(), activePnqBlr.getId())
                .doesNotContain(pnqToInactiveBom.getId(), inactiveBomToPnq.getId());
    }

    @Test
    void refresherIsNotRegisteredOutsideDevProfileAndValidatesDaysAhead() {
        assertThat(applicationContext.getBeansOfType(DevSampleScheduleRefresher.class)).isEmpty();
        assertThatThrownBy(() -> new DevSampleScheduleRefresher(routeRepository, busRepository, scheduleRepository, clock, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DevSampleScheduleRefresher(routeRepository, busRepository, scheduleRepository, clock, 31))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
