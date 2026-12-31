package com.busbooking.service.payment;

import com.busbooking.entity.Payment;
import com.busbooking.entity.PaymentEvent;
import com.busbooking.repository.PaymentEventRepository;
import com.busbooking.repository.PaymentRepository;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stage A — separate short read-only transaction resolving the target payment and
 * its immutable {@code schedule_id} from persisted provider-scoped correlation fields.
 *
 * <p>Closes completely before Stage B begins so Stage B starts with zero retained
 * snapshot and acquires {@code bus_schedules} FIRST.</p>
 */
@Service
public class PaymentScheduleLookupService {

    private final PaymentEventRepository eventRepository;
    private final PaymentRepository paymentRepository;

    public PaymentScheduleLookupService(
            PaymentEventRepository eventRepository,
            PaymentRepository paymentRepository
    ) {
        this.eventRepository = eventRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public LookupResult resolveForEvent(Long eventId) {
        PaymentEvent event = eventRepository.findById(eventId).orElse(null);
        if (event == null) {
            return LookupResult.unmatched();
        }
        return resolveByCorrelation(
                event.getProvider(),
                event.getPaymentRef(),
                event.getProviderOrderId(),
                event.getProviderPaymentId()
        );
    }

    @Transactional(readOnly = true)
    public LookupResult resolveByCorrelation(
            String provider,
            String paymentRef,
            String providerOrderId,
            String providerPaymentId
    ) {
        Set<Long> matchedPaymentIds = new HashSet<>();
        boolean sawAnyIdentifier = false;

        if (paymentRef != null && !paymentRef.isBlank()) {
            sawAnyIdentifier = true;
            Optional<Payment> byRef = paymentRepository.findByPaymentRef(paymentRef);
            if (byRef.isPresent()) {
                Payment p = byRef.get();
                if (!provider.equalsIgnoreCase(p.getProvider())) {
                    return LookupResult.ambiguous();
                }
                matchedPaymentIds.add(p.getId());
            }
        }
        if (providerOrderId != null && !providerOrderId.isBlank()) {
            sawAnyIdentifier = true;
            Optional<Payment> byOrder = paymentRepository.findByProviderAndProviderOrderId(provider, providerOrderId);
            if (byOrder.isPresent()) {
                matchedPaymentIds.add(byOrder.get().getId());
            }
        }
        if (providerPaymentId != null && !providerPaymentId.isBlank()) {
            sawAnyIdentifier = true;
            Optional<Payment> byPayment = paymentRepository.findByProviderAndProviderPaymentId(provider, providerPaymentId);
            if (byPayment.isPresent()) {
                matchedPaymentIds.add(byPayment.get().getId());
            }
        }

        if (!sawAnyIdentifier || matchedPaymentIds.isEmpty()) {
            return LookupResult.unmatched();
        }
        if (matchedPaymentIds.size() > 1) {
            return LookupResult.ambiguous();
        }

        Long paymentId = matchedPaymentIds.iterator().next();
        Payment payment = paymentRepository.findWithBookingAndScheduleById(paymentId).orElse(null);
        if (payment == null) {
            return LookupResult.unmatched();
        }
        return new LookupResult(
                Outcome.RESOLVED,
                payment.getId(),
                payment.getBooking().getId(),
                payment.getBooking().getSchedule().getId()
        );
    }

    public enum Outcome {
        RESOLVED,
        UNMATCHED,
        AMBIGUOUS
    }

    public record LookupResult(Outcome outcome, Long paymentId, Long bookingId, Long scheduleId) {
        public static LookupResult unmatched() {
            return new LookupResult(Outcome.UNMATCHED, null, null, null);
        }

        public static LookupResult ambiguous() {
            return new LookupResult(Outcome.AMBIGUOUS, null, null, null);
        }
    }
}
