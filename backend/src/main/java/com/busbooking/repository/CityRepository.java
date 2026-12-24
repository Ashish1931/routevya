package com.busbooking.repository;

import com.busbooking.entity.City;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CityRepository extends JpaRepository<City, Long> {
    Optional<City> findByCode(String code);

    Optional<City> findByCodeIgnoreCaseAndActiveTrue(String code);

    List<City> findByActiveTrueOrderByNameAsc();

    List<City> findByActiveTrueOrderByNameAscCodeAsc();

    @Query("""
            SELECT c FROM City c
            WHERE c.active = true
              AND (LOWER(c.name) LIKE CONCAT(LOWER(:prefix), '%') ESCAPE '\\'
                   OR LOWER(c.code) LIKE CONCAT(LOWER(:prefix), '%') ESCAPE '\\')
            ORDER BY c.name ASC, c.code ASC
            """)
    List<City> findActiveByNameOrCodePrefix(@Param("prefix") String prefix);
}
