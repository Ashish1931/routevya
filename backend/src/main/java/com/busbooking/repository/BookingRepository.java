package com.busbooking.repository;

import com.busbooking.entity.Booking;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.repository.projection.ExpiredDraftRef;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    Optional<Booking> findByAccessTokenHash(String accessTokenHash);
    Optional<Booking> findByDisplayCode(String displayCode);
    List<Booking> findByStatusAndExpiresAtUtcLessThanEqual(BookingStatus status, Instant cutoffUtc);
    List<Booking> findBySchedule_IdAndStatusAndExpiresAtUtcLessThanEqual(
            Long scheduleId,
            BookingStatus status,
            Instant cutoffUtc
    );

    @EntityGraph(attributePaths = {
            "schedule",
            "schedule.route",
            "schedule.bus",
            "schedule.bus.operator"
    })
    @Query("SELECT b FROM Booking b WHERE b.accessTokenHash = :accessTokenHash")
    Optional<Booking> findDetailedByAccessTokenHash(@Param("accessTokenHash") String accessTokenHash);

    @Query("""
            SELECT new com.busbooking.repository.projection.ExpiredDraftRef(b.id, b.schedule.id)
            FROM Booking b
            WHERE b.status = :status
              AND b.expiresAtUtc <= :nowUtc
            ORDER BY b.expiresAtUtc ASC, b.id ASC
            """)
    List<ExpiredDraftRef> findExpiredDraftRefs(
            @Param("status") BookingStatus status,
            @Param("nowUtc") Instant nowUtc,
            Pageable pageable
    );

    @Query("""
            SELECT b FROM Booking b
            WHERE b.id IN :ids
              AND b.schedule.id = :scheduleId
              AND b.status = :status
              AND b.expiresAtUtc <= :nowUtc
            """)
    List<Booking> findExpiredDraftsByIdsAndSchedule(
            @Param("ids") List<Long> ids,
            @Param("scheduleId") Long scheduleId,
            @Param("status") BookingStatus status,
            @Param("nowUtc") Instant nowUtc
    );
}
