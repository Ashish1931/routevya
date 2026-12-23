package com.busbooking.repository;

import com.busbooking.entity.BusRoute;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BusRouteRepository extends JpaRepository<BusRoute, Long> {
    Optional<BusRoute> findByOriginCity_CodeAndDestinationCity_Code(String originCode, String destinationCode);
    List<BusRoute> findByActiveTrue();
}
