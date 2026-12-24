package com.busbooking.controller;

import com.busbooking.dto.BusDetailsDto;
import com.busbooking.dto.BusSearchResponse;
import com.busbooking.entity.enums.BusType;
import com.busbooking.service.BusSearchService;
import com.busbooking.service.BusService;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/buses")
public class BusController {

    private final BusSearchService busSearchService;
    private final BusService busService;

    public BusController(BusSearchService busSearchService, BusService busService) {
        this.busSearchService = busSearchService;
        this.busService = busService;
    }

    @GetMapping("/search")
    public BusSearchResponse searchBuses(
            @RequestParam(name = "origin") String origin,
            @RequestParam(name = "destination") String destination,
            @RequestParam(name = "date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "busType", required = false) BusType busType,
            @RequestParam(name = "maxFare", required = false) BigDecimal maxFare,
            @RequestParam(name = "sort", defaultValue = BusSearchService.DEFAULT_SORT) String sort,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size
    ) {
        return busSearchService.search(origin, destination, date, busType, maxFare, sort, page, size);
    }

    @GetMapping("/{id}")
    public BusDetailsDto getBusDetails(@PathVariable("id") Long id) {
        return busService.getBusDetails(id);
    }
}
