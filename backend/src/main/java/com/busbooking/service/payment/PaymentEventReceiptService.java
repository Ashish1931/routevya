package com.busbooking.service.payment;

import com.busbooking.entity.PaymentEvent;
import com.busbooking.entity.enums.PaymentEventProcessingStatus;
import com.busbooking.repository.PaymentEventRepository;
import com.busbooking.service.payment.PaymentProviderAdapter.VerifiedWebhookEvent;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Independent Transaction 1 for verified webhook event receipt.
 *
 * <p>Persists normalized correlation identifiers and {@code RECEIVED} status with
 * {@code payment_id = NULL}. <strong>Never</strong> reads or mutates {@code payments},
 * {@code bookings}, or {@code booking_seats}, and commits completely before Stage A.</p>
 */
@Service
public class PaymentEventReceiptService {

    private final PaymentEventRepository eventRepository;
    private final Clock clock;

    public PaymentEventReceiptService(PaymentEventRepository eventRepository, Clock clock) {
        this.eventRepository = eventRepository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ReceiptResult insertReceivedEvent(VerifiedWebhookEvent event, String payloadSha256) {
        PaymentEvent saved = eventRepository.saveAndFlush(new PaymentEvent(
                event.provider(),
                event.providerEventId(),
                event.paymentRef(),
                event.providerOrderId(),
                event.providerPaymentId(),
                event.eventType().name(),
                payloadSha256,
                PaymentEventProcessingStatus.RECEIVED,
                clock.instant()
        ));
        return new ReceiptResult(saved.getId(), saved.getProcessingStatus(), saved.getPayloadSha256(), false);
    }

    @Transactional(readOnly = true)
    public ReceiptResult findExistingReceipt(String provider, String providerEventId) {
        PaymentEvent existing = eventRepository.findByProviderAndProviderEventId(provider, providerEventId)
                .orElseThrow(() -> new IllegalStateException("Expected duplicate payment event row was not found."));
        return new ReceiptResult(existing.getId(), existing.getProcessingStatus(), existing.getPayloadSha256(), true);
    }

    /**
     * Atomically transitions a {@code RECEIVED} receipt to {@code FAILED_NEEDS_REVIEW}
     * without locking {@code bus_schedules}. Never overwrites {@code PROCESSED},
     * {@code IGNORED}, or already-quarantined events.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markNeedsReview(Long eventId) {
        int updated = eventRepository.transitionStatusIfExpected(
                eventId,
                PaymentEventProcessingStatus.RECEIVED,
                PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW,
                clock.instant()
        );
        return updated > 0;
    }

    public record ReceiptResult(
            Long eventId,
            PaymentEventProcessingStatus status,
            String payloadSha256,
            boolean duplicate
    ) {}
}
