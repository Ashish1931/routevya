package com.busbooking.repository;

import com.busbooking.entity.City;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CityRepository extends JpaRepository<City, Long> {
    Optional<City> findByCode(String code);
    List<City> findByActiveTrueOrderByNameAsc();
}
