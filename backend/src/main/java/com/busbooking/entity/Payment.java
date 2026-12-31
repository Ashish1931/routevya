package com.busbooking.entity;

import com.busbooking.entity.enums.PaymentStatus;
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
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(
        name = "payments",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_payments_payment_ref", columnNames = "payment_ref"),
                @UniqueConstraint(name = "uk_payments_provider_order", columnNames = {"provider", "provider_order_id"}),
                @UniqueConstraint(name = "uk_payments_provider_payment", columnNames = {"provider", "provider_payment_id"}),
                @UniqueConstraint(name = "uk_payments_booking_idempotency", columnNames = {"booking_id", "idempotency_key"})
        }
)
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Stable merchant reference persisted before calling any payment provider. */
    @Column(name = "payment_ref", nullable = false, length = 40)
    private String paymentRef;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Column(name = "provider", nullable = false, length = 32)
    private String provider;

    @Column(name = "provider_order_id", length = 128)
    private String providerOrderId;

    @Column(name = "provider_payment_id", length = 128)
    private String providerPaymentId;

    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", nullable = false, columnDefinition = "CHAR(64)")
    private String requestFingerprint;

    @Column(name = "amount_inr", nullable = false, precision = 10, scale = 2)
    private BigDecimal amountInr;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "currency", nullable = false, columnDefinition = "CHAR(3)")
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private PaymentStatus status;

    /** MySQL stored generated column: 1 for INITIATED/PENDING/CAPTURED, NULL otherwise. */
    @Column(name = "active_attempt_flag", columnDefinition = "TINYINT", insertable = false, updatable = false)
    private Byte activeAttemptFlag;

    @Column(name = "failure_reason", length = 64)
    private String failureReason;

    @Column(name = "created_at_utc", nullable = false, columnDefinition = "DATETIME(3)")
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false, columnDefinition = "DATETIME(3)")
    private Instant updatedAtUtc;

    @Column(name = "captured_at_utc", columnDefinition = "DATETIME(3)")
    private Instant capturedAtUtc;

    @Column(name = "is_sample", nullable = false)
    private boolean sample = true;

    protected Payment() {}

    public Payment(
            String paymentRef,
            Booking booking,
            String provider,
            String idempotencyKey,
            String requestFingerprint,
            BigDecimal amountInr,
            long amountPaise,
            String currency,
            PaymentStatus status,
            Instant createdAtUtc,
            boolean sample
    ) {
        this.paymentRef = paymentRef;
        this.booking = booking;
        this.provider = provider;
        this.idempotencyKey = idempotencyKey;
        this.requestFingerprint = requestFingerprint;
        this.amountInr = amountInr;
        this.amountPaise = amountPaise;
        this.currency = currency;
        this.status = status;
        this.createdAtUtc = createdAtUtc;
        this.updatedAtUtc = createdAtUtc;
        this.sample = sample;
    }

    public Long getId() { return id; }
    public String getPaymentRef() { return paymentRef; }
    public Booking getBooking() { return booking; }
    public String getProvider() { return provider; }
    public String getProviderOrderId() { return providerOrderId; }
    public String getProviderPaymentId() { return providerPaymentId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestFingerprint() { return requestFingerprint; }
    public BigDecimal getAmountInr() { return amountInr; }
    public long getAmountPaise() { return amountPaise; }
    public String getCurrency() { return currency; }
    public PaymentStatus getStatus() { return status; }
    public Byte getActiveAttemptFlag() { return activeAttemptFlag; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAtUtc() { return createdAtUtc; }
    public Instant getUpdatedAtUtc() { return updatedAtUtc; }
    public Instant getCapturedAtUtc() { return capturedAtUtc; }
    public boolean isSample() { return sample; }

    public void setProviderOrderId(String providerOrderId) {
        this.providerOrderId = providerOrderId;
    }

    public void setProviderPaymentId(String providerPaymentId) {
        this.providerPaymentId = providerPaymentId;
    }

    public void setStatus(PaymentStatus status, Instant updatedAtUtc) {
        this.status = status;
        this.updatedAtUtc = updatedAtUtc;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public void setCapturedAtUtc(Instant capturedAtUtc) {
        this.capturedAtUtc = capturedAtUtc;
    }
}
