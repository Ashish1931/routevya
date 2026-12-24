package com.busbooking.dto;

import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.ScheduleStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Read-only snapshot of physical seats and availability for a single schedule.
 * Availability is point-in-time only and is NOT a reservation or lock guarantee.
 * Never includes passenger information, contact details, or booking credentials.
 */
public record SeatMapResponse(
        Long scheduleId,
        ScheduleStatus scheduleStatus,
        LocalDate serviceDate,
        Instant departureAtUtc,
        Instant arrivalAtUtc,
        String timezone,
        Long busId,
        String busModel,
        BusType busType,
        String operatorName,
        BigDecimal baseFareInr,
        boolean isSample,
        Instant snapshotAtUtc,
        int totalSeats,
        int availableSeats,
        int heldSeats,
        int bookedSeats,
        List<SeatMapItemDto> seats
) {}
