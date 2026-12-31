package com.busbooking.repository;

import com.busbooking.entity.PaymentEvent;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {
    Optional<PaymentEvent> findByProviderAndProviderEventId(String provider, String providerEventId);
}
