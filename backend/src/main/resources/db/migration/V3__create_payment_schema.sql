-- ============================================================================
-- Routevya Phase 3H — Payment & Webhook Event Schema (MySQL 8.4 / InnoDB)
-- Preserves V1__init_baseline.sql and V2__create_booking_schema.sql unchanged.
-- All UTC timestamps use DATETIME(3); amounts store exact INR DECIMAL + paise.
-- ============================================================================

CREATE TABLE payments (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    -- Stable merchant reference persisted before calling any payment provider.
    payment_ref         VARCHAR(40)   NOT NULL,
    booking_id          BIGINT        NOT NULL,
    provider            VARCHAR(32)   NOT NULL,
    provider_order_id   VARCHAR(128)  NULL,
    provider_payment_id VARCHAR(128)  NULL,
    idempotency_key     VARCHAR(64)   NOT NULL,
    request_fingerprint CHAR(64)      NOT NULL,
    amount_inr          DECIMAL(10,2) NOT NULL,
    amount_paise        BIGINT        NOT NULL,
    currency            CHAR(3)       NOT NULL,
    status              VARCHAR(24)   NOT NULL,
    -- Stored generated column: 1 for active/captured attempts, NULL for FAILED/CANCELLED.
    -- Guarantees at most one in-flight or captured payment per booking while retaining
    -- unlimited historical failed/cancelled attempts.
    active_attempt_flag TINYINT       AS (
        CASE WHEN status IN ('INITIATED', 'PENDING', 'CAPTURED') THEN 1 ELSE NULL END
    ) STORED,
    failure_reason      VARCHAR(64)   NULL,
    created_at_utc      DATETIME(3)   NOT NULL,
    updated_at_utc      DATETIME(3)   NOT NULL,
    captured_at_utc     DATETIME(3)   NULL,
    is_sample           BOOLEAN       NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_payments_payment_ref UNIQUE (payment_ref),
    CONSTRAINT uk_payments_provider_order UNIQUE (provider, provider_order_id),
    CONSTRAINT uk_payments_provider_payment UNIQUE (provider, provider_payment_id),
    CONSTRAINT uk_payments_booking_idempotency UNIQUE (booking_id, idempotency_key),
    CONSTRAINT uk_payments_booking_active UNIQUE (booking_id, active_attempt_flag),
    CONSTRAINT fk_payments_booking FOREIGN KEY (booking_id) REFERENCES bookings (id),
    CONSTRAINT chk_payments_amount_inr CHECK (amount_inr >= 0),
    CONSTRAINT chk_payments_amount_paise CHECK (amount_paise >= 0),
    CONSTRAINT chk_payments_amount_consistency CHECK (amount_paise = ROUND(amount_inr * 100)),
    CONSTRAINT chk_payments_currency CHECK (currency = 'INR'),
    CONSTRAINT chk_payments_status CHECK (status IN (
        'INITIATED', 'PENDING', 'CAPTURED', 'FAILED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED'
    ))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_payments_booking ON payments (booking_id);
CREATE INDEX idx_payments_status_updated ON payments (status, updated_at_utc);

CREATE TABLE payment_events (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    provider            VARCHAR(32)  NOT NULL,
    provider_event_id   VARCHAR(128) NOT NULL,
    -- Nullable normalized correlation fields extracted from verified payloads.
    -- Non-unique because a single payment can emit multiple distinct provider events.
    payment_ref         VARCHAR(40)  NULL,
    provider_order_id   VARCHAR(128) NULL,
    provider_payment_id VARCHAR(128) NULL,
    -- Intentionally NULL during Event Receipt; linked only in Stage B after verification.
    payment_id          BIGINT       NULL,
    event_type          VARCHAR(64)  NOT NULL,
    -- SHA-256 digest only — never store raw webhook bodies, signatures, or PII.
    payload_sha256      CHAR(64)     NOT NULL,
    processing_status   VARCHAR(24)  NOT NULL,
    received_at_utc     DATETIME(3)  NOT NULL,
    processed_at_utc    DATETIME(3)  NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_pevents_provider_event UNIQUE (provider, provider_event_id),
    CONSTRAINT fk_pevents_payment FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT chk_pevents_processing_status CHECK (processing_status IN (
        'RECEIVED', 'PROCESSED', 'IGNORED', 'FAILED_NEEDS_REVIEW'
    ))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_pevents_provider_order ON payment_events (provider, provider_order_id);
CREATE INDEX idx_pevents_provider_payment ON payment_events (provider, provider_payment_id);
CREATE INDEX idx_pevents_payment_ref ON payment_events (payment_ref);
CREATE INDEX idx_pevents_status_received ON payment_events (processing_status, received_at_utc);
