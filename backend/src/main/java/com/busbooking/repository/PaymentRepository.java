package com.busbooking.repository;

import com.busbooking.entity.Payment;
import com.busbooking.entity.enums.PaymentStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findByPaymentRef(String paymentRef);

    Optional<Payment> findByProviderAndProviderOrderId(String provider, String providerOrderId);

    Optional<Payment> findByProviderAndProviderPaymentId(String provider, String providerPaymentId);

    Optional<Payment> findByBooking_IdAndIdempotencyKey(Long bookingId, String idempotencyKey);

    List<Payment> findByBooking_IdOrderByCreatedAtUtcDescIdDesc(Long bookingId);

    List<Payment> findByBooking_IdAndStatusIn(Long bookingId, Collection<PaymentStatus> statuses);

    List<Payment> findByBooking_IdInAndStatusIn(
            Collection<Long> bookingIds,
            Collection<PaymentStatus> statuses
    );

    Optional<Payment> findFirstByBooking_IdOrderByCreatedAtUtcDescIdDesc(Long bookingId);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.booking b
            JOIN FETCH b.schedule s
            WHERE p.id = :paymentId
            """)
    Optional<Payment> findWithBookingAndScheduleById(@Param("paymentId") Long paymentId);
}
