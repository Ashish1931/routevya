package com.busbooking.repository;

import com.busbooking.entity.Booking;
import com.busbooking.entity.enums.BookingStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
}
