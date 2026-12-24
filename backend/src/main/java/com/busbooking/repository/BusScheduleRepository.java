package com.busbooking.repository;

import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.ScheduleStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BusScheduleRepository extends JpaRepository<BusSchedule, Long> {
    List<BusSchedule> findByRoute_IdAndServiceDateAndStatus(Long routeId, LocalDate serviceDate, ScheduleStatus status);

    boolean existsByBus_IdAndDepartureAtUtc(Long busId, Instant departureAtUtc);

    @Query("""
            SELECT s FROM BusSchedule s
            JOIN FETCH s.route r
            JOIN FETCH s.bus b
            JOIN FETCH b.operator op
            WHERE s.id = :id
            """)
    Optional<BusSchedule> findDetailedById(@Param("id") Long id);

    @Query(
            value = """
                    SELECT s FROM BusSchedule s
                    JOIN FETCH s.route r
                    JOIN FETCH r.originCity o
                    JOIN FETCH r.destinationCity d
                    JOIN FETCH s.bus b
                    JOIN FETCH b.operator op
                    WHERE o.code = :originCode
                      AND d.code = :destinationCode
                      AND r.active = true
                      AND o.active = true
                      AND d.active = true
                      AND s.serviceDate = :serviceDate
                      AND s.status = com.busbooking.entity.enums.ScheduleStatus.SCHEDULED
                      AND s.departureAtUtc > :nowUtc
                      AND (:busType IS NULL OR b.busType = :busType)
                      AND (:maxFare IS NULL OR s.baseFareInr <= :maxFare)
                    """,
            countQuery = """
                    SELECT COUNT(s) FROM BusSchedule s
                    JOIN s.route r
                    JOIN r.originCity o
                    JOIN r.destinationCity d
                    JOIN s.bus b
                    WHERE o.code = :originCode
                      AND d.code = :destinationCode
                      AND r.active = true
                      AND o.active = true
                      AND d.active = true
                      AND s.serviceDate = :serviceDate
                      AND s.status = com.busbooking.entity.enums.ScheduleStatus.SCHEDULED
                      AND s.departureAtUtc > :nowUtc
                      AND (:busType IS NULL OR b.busType = :busType)
                      AND (:maxFare IS NULL OR s.baseFareInr <= :maxFare)
                    """
    )
    Page<BusSchedule> searchScheduled(
            @Param("originCode") String originCode,
            @Param("destinationCode") String destinationCode,
            @Param("serviceDate") LocalDate serviceDate,
            @Param("nowUtc") Instant nowUtc,
            @Param("busType") BusType busType,
            @Param("maxFare") BigDecimal maxFare,
            Pageable pageable
    );
}
