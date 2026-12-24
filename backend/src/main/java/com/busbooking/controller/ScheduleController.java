package com.busbooking.controller;

import com.busbooking.dto.SeatMapResponse;
import com.busbooking.service.SeatAvailabilityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/schedules")
public class ScheduleController {

    private final SeatAvailabilityService seatAvailabilityService;

    public ScheduleController(SeatAvailabilityService seatAvailabilityService) {
        this.seatAvailabilityService = seatAvailabilityService;
    }

    @GetMapping("/{scheduleId}/seats")
    public SeatMapResponse getSeatMap(@PathVariable("scheduleId") Long scheduleId) {
        return seatAvailabilityService.getSeatMap(scheduleId);
    }
}
