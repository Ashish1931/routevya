package com.busbooking.repository;

import com.busbooking.entity.Booking;
import com.busbooking.entity.enums.BookingStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    Optional<Booking> findByAccessTokenHash(String accessTokenHash);
    Optional<Booking> findByDisplayCode(String displayCode);
    List<Booking> findByStatusAndExpiresAtUtcLessThanEqual(BookingStatus status, Instant cutoffUtc);
    List<Booking> findBySchedule_IdAndStatusAndExpiresAtUtcLessThanEqual(
            Long scheduleId,
            BookingStatus status,
            Instant cutoffUtc
    );
}
