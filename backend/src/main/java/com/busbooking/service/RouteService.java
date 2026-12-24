package com.busbooking.service;

import com.busbooking.dto.RouteDto;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.City;
import com.busbooking.exception.BadRequestException;
import com.busbooking.repository.BusRouteRepository;
import com.busbooking.repository.CityRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RouteService {

    private final BusRouteRepository routeRepository;
    private final CityRepository cityRepository;

    public RouteService(BusRouteRepository routeRepository, CityRepository cityRepository) {
        this.routeRepository = routeRepository;
        this.cityRepository = cityRepository;
    }

    @Transactional(readOnly = true)
    public List<RouteDto> listActiveRoutes(String originParam, String destinationParam) {
        String originCode = resolveActiveCityCodeIfPresent(originParam, "origin");
        String destinationCode = resolveActiveCityCodeIfPresent(destinationParam, "destination");

        List<BusRoute> routes = routeRepository.findActiveRoutes(originCode, destinationCode);
        return routes.stream()
                .map(RouteService::toDto)
                .toList();
    }

    private String resolveActiveCityCodeIfPresent(String rawCode, String fieldName) {
        if (rawCode == null || rawCode.trim().isEmpty()) {
            return null;
        }
        String normalized = rawCode.trim();
        City city = cityRepository.findByCodeIgnoreCaseAndActiveTrue(normalized)
                .orElseThrow(() -> new BadRequestException(
                        "Unknown or inactive " + fieldName + " city code: " + normalized
                ));
        return city.getCode();
    }

    private static RouteDto toDto(BusRoute route) {
        return new RouteDto(
                route.getId(),
                CityService.toDto(route.getOriginCity()),
                CityService.toDto(route.getDestinationCity()),
                route.getApproxDistanceKm(),
                route.getApproxDurationMinutes(),
                route.isSample()
        );
    }
}
