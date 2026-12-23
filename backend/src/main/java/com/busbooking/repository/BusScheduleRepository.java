package com.busbooking.repository;

import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.enums.ScheduleStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BusScheduleRepository extends JpaRepository<BusSchedule, Long> {
    List<BusSchedule> findByRoute_IdAndServiceDateAndStatus(Long routeId, LocalDate serviceDate, ScheduleStatus status);
}
