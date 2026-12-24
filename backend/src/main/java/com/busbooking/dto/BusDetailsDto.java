package com.busbooking.dto;

import com.busbooking.entity.enums.BusType;
import java.util.List;

/**
 * Public bus details DTO. {@code totalSeats} is physical capacity only.
 */
public record BusDetailsDto(
        Long id,
        String modelName,
        BusType busType,
        int totalSeats,
        List<String> amenities,
        String operatorName,
        boolean isSample
) {}
