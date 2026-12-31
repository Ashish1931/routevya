package com.busbooking.entity;

import com.busbooking.entity.enums.PaymentEventProcessingStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

@Entity
@Table(
        name = "payment_events",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_pevents_provider_event", columnNames = {"provider", "provider_event_id"})
        }
)
public class PaymentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "provider", nullable = false, length = 32)
    private String provider;

    @Column(name = "provider_event_id", nullable = false, length = 128)
    private String providerEventId;

    @Column(name = "payment_ref", length = 40)
    private String paymentRef;

    @Column(name = "provider_order_id", length = 128)
    private String providerOrderId;

    @Column(name = "provider_payment_id", length = 128)
    private String providerPaymentId;

    /** Remains NULL during Event Receipt; linked in Stage B only after verification. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id")
    private Payment payment;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    /** SHA-256 hex digest of verified raw payload — zero raw bodies or PII stored. */
    @Column(name = "payload_sha256", nullable = false, columnDefinition = "CHAR(64)")
    private String payloadSha256;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 24)
    private PaymentEventProcessingStatus processingStatus;

    @Column(name = "received_at_utc", nullable = false, columnDefinition = "DATETIME(3)")
    private Instant receivedAtUtc;

    @Column(name = "processed_at_utc", columnDefinition = "DATETIME(3)")
    private Instant processedAtUtc;

    protected PaymentEvent() {}

    public PaymentEvent(
            String provider,
            String providerEventId,
            String paymentRef,
            String providerOrderId,
            String providerPaymentId,
            String eventType,
            String payloadSha256,
            PaymentEventProcessingStatus processingStatus,
            Instant receivedAtUtc
    ) {
        this.provider = provider;
        this.providerEventId = providerEventId;
        this.paymentRef = paymentRef;
        this.providerOrderId = providerOrderId;
        this.providerPaymentId = providerPaymentId;
        this.eventType = eventType;
        this.payloadSha256 = payloadSha256;
        this.processingStatus = processingStatus;
        this.receivedAtUtc = receivedAtUtc;
    }

    public Long getId() { return id; }
    public String getProvider() { return provider; }
    public String getProviderEventId() { return providerEventId; }
    public String getPaymentRef() { return paymentRef; }
    public String getProviderOrderId() { return providerOrderId; }
    public String getProviderPaymentId() { return providerPaymentId; }
    public Payment getPayment() { return payment; }
    public String getEventType() { return eventType; }
    public String getPayloadSha256() { return payloadSha256; }
    public PaymentEventProcessingStatus getProcessingStatus() { return processingStatus; }
    public Instant getReceivedAtUtc() { return receivedAtUtc; }
    public Instant getProcessedAtUtc() { return processedAtUtc; }

    public void setPayment(Payment payment) {
        this.payment = payment;
    }

    public void markProcessed(PaymentEventProcessingStatus status, Instant processedAtUtc) {
        this.processingStatus = status;
        this.processedAtUtc = processedAtUtc;
    }
}
