package com.busbooking.repository;

import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.enums.SeatAllocationStatus;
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

    /**
     * Loads stale active allocations ({@code HELD} or {@code CONFIRMED}) whose parent booking
     * is already {@code EXPIRED} or {@code CANCELLED}, so Phase 3D transitions them to terminal
     * statuses ({@code EXPIRED} or {@code RELEASED}) and releases MySQL's generated
     * {@code active_flag} / {@code active_passenger_flag} before inserting new holds.
     */
    @Query("""
            SELECT bs FROM BookingSeat bs
            JOIN FETCH bs.booking b
            WHERE bs.schedule.id = :scheduleId
              AND bs.allocationStatus IN (
                  com.busbooking.entity.enums.SeatAllocationStatus.HELD,
                  com.busbooking.entity.enums.SeatAllocationStatus.CONFIRMED
              )
              AND b.status IN (
                  com.busbooking.entity.enums.BookingStatus.EXPIRED,
                  com.busbooking.entity.enums.BookingStatus.CANCELLED
              )
            """)
    List<BookingSeat> findStaleActiveAllocationsForSchedule(@Param("scheduleId") Long scheduleId);

    @Query("""
            SELECT bs FROM BookingSeat bs
            JOIN FETCH bs.seat s
            JOIN FETCH bs.passenger p
            WHERE bs.booking.id = :bookingId
            ORDER BY s.deck ASC, s.rowNum ASC, s.colNum ASC
            """)
    List<BookingSeat> findDetailedByBookingId(@Param("bookingId") Long bookingId);

    List<BookingSeat> findByBooking_IdInAndAllocationStatus(
            List<Long> bookingIds,
            SeatAllocationStatus allocationStatus
    );
}
