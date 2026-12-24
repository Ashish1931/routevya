package com.busbooking.service;

import com.busbooking.dto.BusDetailsDto;
import com.busbooking.entity.Bus;
import com.busbooking.exception.ResourceNotFoundException;
import com.busbooking.repository.BusRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusService {

    private final BusRepository busRepository;
    private final AmenitiesParser amenitiesParser;

    public BusService(BusRepository busRepository, AmenitiesParser amenitiesParser) {
        this.busRepository = busRepository;
        this.amenitiesParser = amenitiesParser;
    }

    @Transactional(readOnly = true)
    public BusDetailsDto getBusDetails(Long id) {
        Bus bus = busRepository.findWithOperatorById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bus not found with id: " + id));

        boolean isSample = bus.isSample() || bus.getOperator().isSample();

        return new BusDetailsDto(
                bus.getId(),
                bus.getModelName(),
                bus.getBusType(),
                bus.getTotalSeats(),
                amenitiesParser.parse(bus.getAmenitiesJson(), bus.getId()),
                bus.getOperator().getName(),
                isSample
        );
    }
}
