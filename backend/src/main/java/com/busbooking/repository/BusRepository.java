package com.busbooking.repository;

import com.busbooking.entity.Bus;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BusRepository extends JpaRepository<Bus, Long> {
    @EntityGraph(attributePaths = {"operator"})
    Optional<Bus> findByRegistrationCode(String registrationCode);

    @EntityGraph(attributePaths = {"operator"})
    Optional<Bus> findWithOperatorById(Long id);
}
