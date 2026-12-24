package com.busbooking.entity;

import com.busbooking.entity.enums.BookingStatus;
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
        name = "bookings",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_bookings_display_code", columnNames = "display_code"),
                @UniqueConstraint(name = "uk_bookings_access_token_hash", columnNames = "access_token_hash")
        }
)
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Short human-readable support label only; NOT an access credential. */
    @Column(name = "display_code", nullable = false, length = 24)
    private String displayCode;

    /** SHA-256 hex digest of a 256-bit CSPRNG opaque access token (never plaintext). */
    @Column(name = "access_token_hash", nullable = false, columnDefinition = "CHAR(64)")
    private String accessTokenHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "schedule_id", nullable = false)
    private BusSchedule schedule;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BookingStatus status = BookingStatus.DRAFT;

    @Column(name = "contact_email", nullable = false, length = 160)
    private String contactEmail;

    @Column(name = "contact_phone", nullable = false, length = 32)
    private String contactPhone;

    @Column(name = "total_amount_inr", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmountInr;

    @Column(name = "created_at_utc", nullable = false, columnDefinition = "DATETIME(3)")
    private Instant createdAtUtc;

    @Column(name = "expires_at_utc", nullable = false, columnDefinition = "DATETIME(3)")
    private Instant expiresAtUtc;

    @Column(name = "is_sample", nullable = false)
    private boolean sample = true;

    protected Booking() {}

    public Booking(
            String displayCode,
            String accessTokenHash,
            BusSchedule schedule,
            BookingStatus status,
            String contactEmail,
            String contactPhone,
            BigDecimal totalAmountInr,
            Instant createdAtUtc,
            Instant expiresAtUtc,
            boolean sample
    ) {
        this.displayCode = displayCode;
        this.accessTokenHash = accessTokenHash;
        this.schedule = schedule;
        this.status = status;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.totalAmountInr = totalAmountInr;
        this.createdAtUtc = createdAtUtc;
        this.expiresAtUtc = expiresAtUtc;
        this.sample = sample;
    }

    public Long getId() { return id; }
    public String getDisplayCode() { return displayCode; }
    public String getAccessTokenHash() { return accessTokenHash; }
    public BusSchedule getSchedule() { return schedule; }
    public BookingStatus getStatus() { return status; }
    public String getContactEmail() { return contactEmail; }
    public String getContactPhone() { return contactPhone; }
    public BigDecimal getTotalAmountInr() { return totalAmountInr; }
    public Instant getCreatedAtUtc() { return createdAtUtc; }
    public Instant getExpiresAtUtc() { return expiresAtUtc; }
    public boolean isSample() { return sample; }

    public void setStatus(BookingStatus status) {
        this.status = status;
    }
}
