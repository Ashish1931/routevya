package com.busbooking.repository;

import com.busbooking.entity.BookingSeat;
import com.busbooking.repository.projection.SeatAllocationView;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingSeatRepository extends JpaRepository<BookingSeat, Long> {
    List<BookingSeat> findByBooking_Id(Long bookingId);
    List<BookingSeat> findBySchedule_IdAndActiveFlag(Long scheduleId, Byte activeFlag);

    /**
     * Loads minimal seat-allocation state without touching passenger or booking PII.
     * Filters by {@code allocationStatus IN (HELD, CONFIRMED)} rather than MySQL's generated
     * {@code active_flag} column so behavior is identical on both MySQL 8.4 and H2.
     */
    @Query("""
            SELECT new com.busbooking.repository.projection.SeatAllocationView(
                bs.seat.id,
                bs.allocationStatus,
                b.status,
                b.expiresAtUtc
            )
            FROM BookingSeat bs
            JOIN bs.booking b
            WHERE bs.schedule.id = :scheduleId
              AND bs.bus.id = :busId
              AND bs.allocationStatus IN (
                  com.busbooking.entity.enums.SeatAllocationStatus.HELD,
                  com.busbooking.entity.enums.SeatAllocationStatus.CONFIRMED
              )
            """)
    List<SeatAllocationView> findActiveAllocationViews(
            @Param("scheduleId") Long scheduleId,
            @Param("busId") Long busId
    );
}
