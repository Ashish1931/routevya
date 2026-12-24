package com.busbooking.service;

import com.busbooking.config.TimeConfig;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.repository.BusRepository;
import com.busbooking.repository.BusRouteRepository;
import com.busbooking.repository.BusScheduleRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Development-only startup initializer that ensures synthetic sample schedules exist for upcoming
 * {@code Asia/Kolkata} service dates so bus-search demonstrations never go stale.
 *
 * <p>Runs once at application startup (no background scheduler); a long-running dev instance
 * must be restarted to roll forward its future schedule window. Double-gated by
 * {@code @Profile("dev")} and {@code app.sample-seed.refresh-enabled=true}. Idempotent
 * (checked against {@code (bus_id, departure_at_utc)}) and non-destructive: never deletes or
 * modifies existing records, and skips any inactive route, inactive origin/destination city,
 * or route/bus/operator not marked {@code is_sample = true}.</p>
 */
@Component
@Profile("dev")
@ConditionalOnProperty(prefix = "app.sample-seed", name = "refresh-enabled", havingValue = "true")
public class DevSampleScheduleRefresher implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevSampleScheduleRefresher.class);
    private static final int MIN_DAYS_AHEAD = 1;
    private static final int MAX_DAYS_AHEAD = 30;

    static final List<SampleScheduleTemplate> TEMPLATES = List.of(
            new SampleScheduleTemplate(
                    "PNQ", "BOM", "SAMPLE-BUS-001",
                    LocalTime.of(7, 0), Duration.ofMinutes(210), new BigDecimal("699.00")
            ),
            new SampleScheduleTemplate(
                    "PNQ", "BOM", "SAMPLE-BUS-002",
                    LocalTime.of(8, 30), Duration.ofMinutes(210), new BigDecimal("499.00")
            ),
            new SampleScheduleTemplate(
                    "BOM", "PNQ", "SAMPLE-BUS-002",
                    LocalTime.of(15, 0), Duration.ofMinutes(210), new BigDecimal("549.00")
            ),
            new SampleScheduleTemplate(
                    "PNQ", "GOI", "SAMPLE-BUS-001",
                    LocalTime.of(22, 0), Duration.ofMinutes(600), new BigDecimal("1199.00")
            ),
            new SampleScheduleTemplate(
                    "PNQ", "BLR", "SAMPLE-BUS-002",
                    LocalTime.of(20, 0), Duration.ofMinutes(900), new BigDecimal("1399.00")
            )
    );

    private final BusRouteRepository routeRepository;
    private final BusRepository busRepository;
    private final BusScheduleRepository scheduleRepository;
    private final Clock clock;
    private final int daysAhead;

    public DevSampleScheduleRefresher(
            BusRouteRepository routeRepository,
            BusRepository busRepository,
            BusScheduleRepository scheduleRepository,
            Clock clock,
            @Value("${app.sample-seed.days-ahead:3}") int daysAhead
    ) {
        if (daysAhead < MIN_DAYS_AHEAD || daysAhead > MAX_DAYS_AHEAD) {
            throw new IllegalArgumentException(
                    "app.sample-seed.days-ahead must be between " + MIN_DAYS_AHEAD + " and " + MAX_DAYS_AHEAD
            );
        }
        this.routeRepository = routeRepository;
        this.busRepository = busRepository;
        this.scheduleRepository = scheduleRepository;
        this.clock = clock;
        this.daysAhead = daysAhead;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int created = refreshUpcomingSchedules();
        log.info("Dev sample schedule refresh completed: created {} schedule(s) for next {} IST day(s)",
                created, daysAhead);
    }

    @Transactional
    public int refreshUpcomingSchedules() {
        LocalDate todayIst = LocalDate.now(clock.withZone(TimeConfig.TRAVEL_ZONE));
        int created = 0;

        for (SampleScheduleTemplate template : TEMPLATES) {
            Optional<BusRoute> routeOpt = routeRepository
                    .findByOriginCity_CodeAndDestinationCity_Code(template.originCode(), template.destinationCode());
            Optional<Bus> busOpt = busRepository.findByRegistrationCode(template.busRegistrationCode());

            if (routeOpt.isEmpty() || busOpt.isEmpty()) {
                log.warn("Skipping sample schedule template {}->{} ({}): required seed catalog record missing",
                        template.originCode(), template.destinationCode(), template.busRegistrationCode());
                continue;
            }

            BusRoute route = routeOpt.get();
            Bus bus = busOpt.get();

            // Never attach synthetic schedules to inactive routes/cities or non-sample catalog records.
            if (!route.isActive()
                    || !route.getOriginCity().isActive()
                    || !route.getDestinationCity().isActive()
                    || !route.isSample()
                    || !bus.isSample()
                    || !bus.getOperator().isSample()) {
                log.warn("Skipping sample schedule template {}->{} ({}): route, city, or catalog record is inactive or non-sample",
                        template.originCode(), template.destinationCode(), template.busRegistrationCode());
                continue;
            }

            for (int dayOffset = 1; dayOffset <= daysAhead; dayOffset++) {
                LocalDate serviceDate = todayIst.plusDays(dayOffset);
                Instant departureAtUtc = serviceDate
                        .atTime(template.departureTimeIst())
                        .atZone(TimeConfig.TRAVEL_ZONE)
                        .toInstant();
                Instant arrivalAtUtc = departureAtUtc.plus(template.duration());

                if (scheduleRepository.existsByBus_IdAndDepartureAtUtc(bus.getId(), departureAtUtc)) {
                    continue;
                }

                scheduleRepository.save(new BusSchedule(
                        route,
                        bus,
                        serviceDate,
                        departureAtUtc,
                        arrivalAtUtc,
                        template.baseFareInr(),
                        ScheduleStatus.SCHEDULED,
                        true
                ));
                created++;
            }
        }
        return created;
    }

    record SampleScheduleTemplate(
            String originCode,
            String destinationCode,
            String busRegistrationCode,
            LocalTime departureTimeIst,
            Duration duration,
            BigDecimal baseFareInr
    ) {}
}
