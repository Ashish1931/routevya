package com.busbooking.repository;

import com.busbooking.entity.BusOperator;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BusOperatorRepository extends JpaRepository<BusOperator, Long> {
    Optional<BusOperator> findByCode(String code);
}
