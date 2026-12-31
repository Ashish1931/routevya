package com.busbooking.repository;

import com.busbooking.entity.PaymentEvent;
import com.busbooking.entity.enums.PaymentEventProcessingStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {

    Optional<PaymentEvent> findByProviderAndProviderEventId(String provider, String providerEventId);

    /**
     * Acquires a row-level write lock on a payment event. In Stage B, callers MUST
     * acquire the parent {@code bus_schedules} lock FIRST before invoking this method.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM PaymentEvent e WHERE e.id = :id")
    Optional<PaymentEvent> findByIdForUpdate(@Param("id") Long id);

    /**
     * Atomically transitions a payment event only if its current status matches
     * {@code expectedStatus}. Prevents quarantining from overwriting terminal states
     * and avoids lock-order inversions because it touches only {@code payment_events}.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PaymentEvent e
            SET e.processingStatus = :targetStatus,
                e.processedAtUtc = :processedAtUtc
            WHERE e.id = :eventId
              AND e.processingStatus = :expectedStatus
            """)
    int transitionStatusIfExpected(
            @Param("eventId") Long eventId,
            @Param("expectedStatus") PaymentEventProcessingStatus expectedStatus,
            @Param("targetStatus") PaymentEventProcessingStatus targetStatus,
            @Param("processedAtUtc") Instant processedAtUtc
    );
}
