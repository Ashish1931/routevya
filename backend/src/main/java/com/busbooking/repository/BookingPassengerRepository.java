package com.busbooking.repository;

import com.busbooking.entity.BookingPassenger;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingPassengerRepository extends JpaRepository<BookingPassenger, Long> {
    List<BookingPassenger> findByBooking_Id(Long bookingId);
}
