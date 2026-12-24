package com.busbooking.repository;

import com.busbooking.entity.BusRoute;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BusRouteRepository extends JpaRepository<BusRoute, Long> {
    @EntityGraph(attributePaths = {"originCity", "destinationCity"})
    Optional<BusRoute> findByOriginCity_CodeAndDestinationCity_Code(String originCode, String destinationCode);

    List<BusRoute> findByActiveTrue();

    @EntityGraph(attributePaths = {"originCity", "destinationCity"})
    @Query("""
            SELECT r FROM BusRoute r
            WHERE r.active = true
              AND r.originCity.active = true
              AND r.destinationCity.active = true
              AND (:originCode IS NULL OR UPPER(r.originCity.code) = UPPER(:originCode))
              AND (:destinationCode IS NULL OR UPPER(r.destinationCity.code) = UPPER(:destinationCode))
            ORDER BY r.originCity.name ASC,
                     r.destinationCity.name ASC,
                     r.originCity.code ASC,
                     r.destinationCity.code ASC,
                     r.id ASC
            """)
    List<BusRoute> findActiveRoutes(
            @Param("originCode") String originCode,
            @Param("destinationCode") String destinationCode
    );
}
