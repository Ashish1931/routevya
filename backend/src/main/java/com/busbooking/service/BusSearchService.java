package com.busbooking.service;

import com.busbooking.config.TimeConfig;
import com.busbooking.dto.BusSearchResponse;
import com.busbooking.dto.BusSearchResultDto;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.City;
import com.busbooking.entity.enums.BusType;
import com.busbooking.exception.BadRequestException;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.CityRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusSearchService {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;
    public static final String DEFAULT_SORT = "departure_asc";

    private static final Map<String, Sort> ALLOWED_SORTS = Map.of(
            "departure_asc", Sort.by(Sort.Order.asc("departureAtUtc"), Sort.Order.asc("id")),
            "fare_asc", Sort.by(Sort.Order.asc("baseFareInr"), Sort.Order.asc("departureAtUtc"), Sort.Order.asc("id")),
            "fare_desc", Sort.by(Sort.Order.desc("baseFareInr"), Sort.Order.asc("departureAtUtc"), Sort.Order.asc("id"))
    );

    private final BusScheduleRepository scheduleRepository;
    private final CityRepository cityRepository;
    private final AmenitiesParser amenitiesParser;
    private final Clock clock;

    public BusSearchService(
            BusScheduleRepository scheduleRepository,
            CityRepository cityRepository,
            AmenitiesParser amenitiesParser,
            Clock clock
    ) {
        this.scheduleRepository = scheduleRepository;
        this.cityRepository = cityRepository;
        this.amenitiesParser = amenitiesParser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BusSearchResponse search(
            String originParam,
            String destinationParam,
            LocalDate date,
            BusType busType,
            BigDecimal maxFare,
            String sortParam,
            int page,
            int size
    ) {
        City origin = requireActiveCity(originParam, "origin");
        City destination = requireActiveCity(destinationParam, "destination");

        if (origin.getCode().equalsIgnoreCase(destination.getCode())) {
            throw new BadRequestException("Origin and destination cities must be different.");
        }

        if (date == null) {
            throw new BadRequestException("Journey date is required.");
        }

        Instant nowUtc = clock.instant();
        LocalDate todayIst = LocalDate.ofInstant(nowUtc, TimeConfig.TRAVEL_ZONE);
        if (date.isBefore(todayIst)) {
            throw new BadRequestException("Journey date cannot be in the past (" + TimeConfig.TRAVEL_ZONE + ").");
        }

        if (maxFare != null && maxFare.signum() < 0) {
            throw new BadRequestException("maxFare must be zero or greater.");
        }

        if (page < 0) {
            throw new BadRequestException("page must be zero or greater.");
        }

        if (size < 1 || size > MAX_SIZE) {
            throw new BadRequestException("size must be between 1 and " + MAX_SIZE + ".");
        }

        Sort sort = resolveSort(sortParam);
        Pageable pageable = PageRequest.of(page, size, sort);

        Page<BusSchedule> resultPage = scheduleRepository.searchScheduled(
                origin.getCode(),
                destination.getCode(),
                date,
                nowUtc,
                busType,
                maxFare,
                pageable
        );

        List<BusSearchResultDto> results = resultPage.getContent().stream()
                .map(this::toResultDto)
                .toList();

        return new BusSearchResponse(
                results,
                resultPage.getNumber(),
                resultPage.getSize(),
                resultPage.getTotalElements(),
                resultPage.getTotalPages(),
                resultPage.isFirst(),
                resultPage.isLast()
        );
    }

    private City requireActiveCity(String rawCode, String fieldName) {
        if (rawCode == null || rawCode.trim().isEmpty()) {
            throw new BadRequestException("Parameter '" + fieldName + "' is required.");
        }
        String normalized = rawCode.trim();
        return cityRepository.findByCodeIgnoreCaseAndActiveTrue(normalized)
                .orElseThrow(() -> new BadRequestException(
                        "Unknown or inactive " + fieldName + " city code: " + normalized
                ));
    }

    private Sort resolveSort(String sortParam) {
        String key = (sortParam == null || sortParam.trim().isEmpty())
                ? DEFAULT_SORT
                : sortParam.trim().toLowerCase(Locale.ROOT);
        Sort sort = ALLOWED_SORTS.get(key);
        if (sort == null) {
            throw new BadRequestException(
                    "Invalid sort value '" + sortParam + "'. Allowed values: departure_asc, fare_asc, fare_desc."
            );
        }
        return sort;
    }

    private BusSearchResultDto toResultDto(BusSchedule schedule) {
        Bus bus = schedule.getBus();
        long durationMinutes = Duration.between(schedule.getDepartureAtUtc(), schedule.getArrivalAtUtc()).toMinutes();

        boolean isSample = schedule.isSample()
                || bus.isSample()
                || bus.getOperator().isSample()
                || schedule.getRoute().isSample();

        return new BusSearchResultDto(
                schedule.getId(),
                bus.getId(),
                CityService.toDto(schedule.getRoute().getOriginCity()),
                CityService.toDto(schedule.getRoute().getDestinationCity()),
                bus.getOperator().getName(),
                bus.getModelName(),
                bus.getBusType(),
                bus.getTotalSeats(),
                amenitiesParser.parse(bus.getAmenitiesJson(), bus.getId()),
                schedule.getServiceDate(),
                schedule.getDepartureAtUtc(),
                schedule.getArrivalAtUtc(),
                TimeConfig.TRAVEL_ZONE.getId(),
                durationMinutes,
                schedule.getBaseFareInr(),
                isSample
        );
    }
}
