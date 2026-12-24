package com.busbooking.service;

import com.busbooking.dto.CityDto;
import com.busbooking.entity.City;
import com.busbooking.repository.CityRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CityService {

    private final CityRepository cityRepository;

    public CityService(CityRepository cityRepository) {
        this.cityRepository = cityRepository;
    }

    @Transactional(readOnly = true)
    public List<CityDto> listActiveCities(String query) {
        String trimmed = query == null ? "" : query.trim();
        List<City> cities = trimmed.isEmpty()
                ? cityRepository.findByActiveTrueOrderByNameAscCodeAsc()
                : cityRepository.findActiveByNameOrCodePrefix(escapeLikePrefix(trimmed));

        return cities.stream()
                .map(CityService::toDto)
                .toList();
    }

    public static CityDto toDto(City city) {
        return new CityDto(city.getCode(), city.getName(), city.getState());
    }

    private static String escapeLikePrefix(String raw) {
        return raw
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
