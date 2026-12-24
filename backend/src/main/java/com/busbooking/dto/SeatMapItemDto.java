package com.busbooking.dto;

import com.busbooking.entity.enums.SeatDeck;
import com.busbooking.entity.enums.SeatType;

public record SeatMapItemDto(
        Long seatId,
        String seatCode,
        SeatDeck deck,
        SeatType seatType,
        int rowNum,
        int colNum,
        SeatAvailabilityStatus status
) {}
