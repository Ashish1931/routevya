package com.busbooking.dto;

import com.busbooking.entity.enums.BusType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Public search result projection for a scheduled bus departure.
 * Note: {@code totalSeats} represents physical bus capacity, NOT seat availability,
 * and {@code baseFareInr} is the schedule's base fare, NOT a final seat-specific fare.
 */
public record BusSearchResultDto(
        Long scheduleId,
        Long busId,
        CityDto origin,
        CityDto destination,
        String operatorName,
        String busModel,
        BusType busType,
        int totalSeats,
        List<String> amenities,
        LocalDate serviceDate,
        Instant departureAtUtc,
        Instant arrivalAtUtc,
        String displayTimezone,
        long durationMinutes,
        BigDecimal baseFareInr,
        boolean isSample
) {}
