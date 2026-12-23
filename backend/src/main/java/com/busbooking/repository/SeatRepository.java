package com.busbooking.repository;

import com.busbooking.entity.Seat;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SeatRepository extends JpaRepository<Seat, Long> {
    List<Seat> findByBus_IdOrderByDeckAscRowNumAscColNumAsc(Long busId);
    Optional<Seat> findByBus_IdAndSeatCode(Long busId, String seatCode);
}
