package com.busbooking.repository;

import com.busbooking.entity.BookingSeat;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingSeatRepository extends JpaRepository<BookingSeat, Long> {
    List<BookingSeat> findByBooking_Id(Long bookingId);
    List<BookingSeat> findBySchedule_IdAndActiveFlag(Long scheduleId, Byte activeFlag);
}
