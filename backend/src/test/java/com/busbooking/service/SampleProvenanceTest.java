package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.busbooking.dto.BusDetailsDto;
import com.busbooking.dto.BusSearchResponse;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusOperator;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.City;
import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.repository.BusRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.CityRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import tools.jackson.databind.ObjectMapper;

class SampleProvenanceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-27T10:00:00Z");
    private static final LocalDate SERVICE_DATE = LocalDate.of(2026, 12, 28);

    private final AmenitiesParser amenitiesParser = new AmenitiesParser(new ObjectMapper());
    private final Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Test
    void searchMarksIsSampleTrueWhenAnyContributingEntityIsSample() {
        assertThat(runSearchWithFlags(false, true, false, false)).isTrue();
        assertThat(runSearchWithFlags(false, false, true, false)).isTrue();
        assertThat(runSearchWithFlags(false, false, false, true)).isTrue();
    }

    @Test
    void searchMarksIsSampleFalseOnlyWhenAllContributingEntitiesAreNonSample() {
        assertThat(runSearchWithFlags(false, false, false, false)).isFalse();
    }

    @Test
    void busDetailsMarksIsSampleTrueWhenOperatorIsSampleAndFalseWhenNeitherIsSample() {
        BusRepository busRepository = mock(BusRepository.class);
        BusService service = new BusService(busRepository, amenitiesParser);

        Bus mixedBus = new Bus(
                new BusOperator("OP1", "Sample Op", null, true),
                "REG-1", "Coach", BusType.AC_SLEEPER, 20, "[]", false
        );
        when(busRepository.findWithOperatorById(1L)).thenReturn(Optional.of(mixedBus));
        BusDetailsDto mixedResult = service.getBusDetails(1L);
        assertThat(mixedResult.isSample()).isTrue();

        Bus liveBus = new Bus(
                new BusOperator("OP2", "Real Op", null, false),
                "REG-2", "Coach", BusType.AC_SLEEPER, 20, "[]", false
        );
        when(busRepository.findWithOperatorById(2L)).thenReturn(Optional.of(liveBus));
        BusDetailsDto liveResult = service.getBusDetails(2L);
        assertThat(liveResult.isSample()).isFalse();
    }

    private boolean runSearchWithFlags(
            boolean scheduleSample,
            boolean busSample,
            boolean operatorSample,
            boolean routeSample
    ) {
        City origin = new City("PNQ", "Pune", "Maharashtra", true);
        City destination = new City("BOM", "Mumbai", "Maharashtra", true);
        BusOperator operator = new BusOperator("OP", "Op", null, operatorSample);
        Bus bus = new Bus(operator, "REG", "Model", BusType.AC_SLEEPER, 20, "[]", busSample);
        BusRoute route = new BusRoute(origin, destination, 150, 210, true, routeSample);
        BusSchedule schedule = new BusSchedule(
                route, bus, SERVICE_DATE,
                Instant.parse("2026-12-28T01:30:00Z"),
                Instant.parse("2026-12-28T05:00:00Z"),
                new BigDecimal("650.00"), ScheduleStatus.SCHEDULED, scheduleSample
        );

        BusScheduleRepository scheduleRepository = mock(BusScheduleRepository.class);
        CityRepository cityRepository = mock(CityRepository.class);

        when(cityRepository.findByCodeIgnoreCaseAndActiveTrue("PNQ")).thenReturn(Optional.of(origin));
        when(cityRepository.findByCodeIgnoreCaseAndActiveTrue("BOM")).thenReturn(Optional.of(destination));
        when(scheduleRepository.searchScheduled(
                eq("PNQ"), eq("BOM"), eq(SERVICE_DATE), eq(FIXED_NOW),
                any(), any(), any(Pageable.class)
        )).thenReturn(new PageImpl<>(List.of(schedule)));

        BusSearchService service = new BusSearchService(scheduleRepository, cityRepository, amenitiesParser, clock);
        BusSearchResponse response = service.search("PNQ", "BOM", SERVICE_DATE, null, null, null, 0, 20);
        return response.results().get(0).isSample();
    }
}
