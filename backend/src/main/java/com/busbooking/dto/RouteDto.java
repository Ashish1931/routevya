package com.busbooking.dto;

public record RouteDto(
        Long id,
        CityDto origin,
        CityDto destination,
        int approxDistanceKm,
        int approxDurationMinutes,
        boolean isSample
) {}
