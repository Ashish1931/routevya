-- ============================================================================
-- Routevya Phase 3A — Core Intercity Bus Booking Schema (MySQL 8.4 / InnoDB)
-- Preserves V1__init_baseline.sql unchanged.
-- All UTC timestamps use DATETIME(3); service_date stores Asia/Kolkata date.
-- ============================================================================

CREATE TABLE cities (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    code       VARCHAR(10)  NOT NULL,
    name       VARCHAR(100) NOT NULL,
    state      VARCHAR(100) NOT NULL,
    is_active  BOOLEAN      NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_cities_code UNIQUE (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_cities_name ON cities (name);

CREATE TABLE bus_operators (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    code         VARCHAR(32)  NOT NULL,
    name         VARCHAR(120) NOT NULL,
    support_note VARCHAR(255) NULL,
    is_sample    BOOLEAN      NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_bus_operators_code UNIQUE (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE buses (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    operator_id       BIGINT        NOT NULL,
    registration_code VARCHAR(32)   NOT NULL,
    model_name        VARCHAR(120)  NOT NULL,
    bus_type          VARCHAR(24)   NOT NULL,
    total_seats       INT           NOT NULL,
    amenities_json    VARCHAR(1000) NULL,
    is_sample         BOOLEAN       NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_buses_registration_code UNIQUE (registration_code),
    CONSTRAINT fk_buses_operator FOREIGN KEY (operator_id) REFERENCES bus_operators (id),
    CONSTRAINT chk_buses_type CHECK (bus_type IN ('AC_SLEEPER', 'NON_AC_SLEEPER', 'AC_SEATER', 'NON_AC_SEATER')),
    CONSTRAINT chk_buses_total_seats CHECK (total_seats > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_buses_operator_type ON buses (operator_id, bus_type);

CREATE TABLE bus_routes (
    id                      BIGINT  NOT NULL AUTO_INCREMENT,
    origin_city_id          BIGINT  NOT NULL,
    destination_city_id     BIGINT  NOT NULL,
    approx_distance_km      INT     NOT NULL,
    approx_duration_minutes INT     NOT NULL,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    is_sample               BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_bus_routes_origin_dest UNIQUE (origin_city_id, destination_city_id),
    CONSTRAINT fk_bus_routes_origin FOREIGN KEY (origin_city_id) REFERENCES cities (id),
    CONSTRAINT fk_bus_routes_destination FOREIGN KEY (destination_city_id) REFERENCES cities (id),
    CONSTRAINT chk_bus_routes_distinct_cities CHECK (origin_city_id <> destination_city_id),
    CONSTRAINT chk_bus_routes_distance CHECK (approx_distance_km > 0),
    CONSTRAINT chk_bus_routes_duration CHECK (approx_duration_minutes > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE bus_schedules (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    route_id         BIGINT        NOT NULL,
    bus_id           BIGINT        NOT NULL,
    service_date     DATE          NOT NULL,
    departure_at_utc DATETIME(3)   NOT NULL,
    arrival_at_utc   DATETIME(3)   NOT NULL,
    base_fare_inr    DECIMAL(10,2) NOT NULL,
    status           VARCHAR(20)   NOT NULL DEFAULT 'SCHEDULED',
    is_sample        BOOLEAN       NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    -- Composite key enables FK enforcement that booked seats belong to this schedule's bus.
    CONSTRAINT uk_schedules_id_bus UNIQUE (id, bus_id),
    CONSTRAINT uk_schedules_bus_departure UNIQUE (bus_id, departure_at_utc),
    CONSTRAINT fk_schedules_route FOREIGN KEY (route_id) REFERENCES bus_routes (id),
    CONSTRAINT fk_schedules_bus FOREIGN KEY (bus_id) REFERENCES buses (id),
    CONSTRAINT chk_schedules_arrival_after_departure CHECK (arrival_at_utc > departure_at_utc),
    CONSTRAINT chk_schedules_fare_non_negative CHECK (base_fare_inr >= 0),
    CONSTRAINT chk_schedules_status CHECK (status IN ('SCHEDULED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_schedules_route_date ON bus_schedules (route_id, service_date, status);

CREATE TABLE seats (
    id        BIGINT      NOT NULL AUTO_INCREMENT,
    bus_id    BIGINT      NOT NULL,
    seat_code VARCHAR(10) NOT NULL,
    deck      VARCHAR(10) NOT NULL,
    seat_type VARCHAR(10) NOT NULL,
    row_num   INT         NOT NULL,
    col_num   INT         NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_seats_bus_code UNIQUE (bus_id, seat_code),
    -- Composite key enables FK enforcement that booked seats belong to the schedule's bus.
    CONSTRAINT uk_seats_id_bus UNIQUE (id, bus_id),
    CONSTRAINT fk_seats_bus FOREIGN KEY (bus_id) REFERENCES buses (id),
    CONSTRAINT chk_seats_deck CHECK (deck IN ('LOWER', 'UPPER')),
    CONSTRAINT chk_seats_type CHECK (seat_type IN ('SEATER', 'SLEEPER')),
    CONSTRAINT chk_seats_row_positive CHECK (row_num > 0),
    CONSTRAINT chk_seats_col_positive CHECK (col_num > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE bookings (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    display_code      VARCHAR(24)   NOT NULL,
    -- SHA-256 hex digest of a 256-bit CSPRNG opaque access token (never store plaintext token).
    access_token_hash CHAR(64)      NOT NULL,
    schedule_id       BIGINT        NOT NULL,
    status            VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    contact_email     VARCHAR(160)  NOT NULL,
    contact_phone     VARCHAR(32)   NOT NULL,
    total_amount_inr  DECIMAL(10,2) NOT NULL,
    created_at_utc    DATETIME(3)   NOT NULL,
    expires_at_utc    DATETIME(3)   NOT NULL,
    is_sample         BOOLEAN       NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_bookings_display_code UNIQUE (display_code),
    CONSTRAINT uk_bookings_access_token_hash UNIQUE (access_token_hash),
    -- Composite key enables FK enforcement that booking_seats.schedule_id matches bookings.schedule_id.
    CONSTRAINT uk_bookings_id_schedule UNIQUE (id, schedule_id),
    CONSTRAINT fk_bookings_schedule FOREIGN KEY (schedule_id) REFERENCES bus_schedules (id),
    CONSTRAINT chk_bookings_status CHECK (status IN ('DRAFT', 'EXPIRED', 'CANCELLED', 'CONFIRMED')),
    CONSTRAINT chk_bookings_amount_non_negative CHECK (total_amount_inr >= 0),
    CONSTRAINT chk_bookings_expiry_after_creation CHECK (expires_at_utc > created_at_utc)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_bookings_status_expiry ON bookings (status, expires_at_utc);

CREATE TABLE booking_passengers (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    booking_id BIGINT       NOT NULL,
    full_name  VARCHAR(120) NOT NULL,
    age        INT          NOT NULL,
    gender     VARCHAR(24)  NOT NULL,
    PRIMARY KEY (id),
    -- Composite key enables FK enforcement that a passenger belongs to the same booking.
    CONSTRAINT uk_passengers_booking_id_id UNIQUE (booking_id, id),
    CONSTRAINT fk_passengers_booking FOREIGN KEY (booking_id) REFERENCES bookings (id),
    CONSTRAINT chk_passengers_age CHECK (age BETWEEN 1 AND 120),
    CONSTRAINT chk_passengers_gender CHECK (gender IN ('MALE', 'FEMALE', 'OTHER', 'PREFER_NOT_TO_SAY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE booking_seats (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    booking_id        BIGINT        NOT NULL,
    schedule_id       BIGINT        NOT NULL,
    bus_id            BIGINT        NOT NULL,
    seat_id           BIGINT        NOT NULL,
    passenger_id      BIGINT        NOT NULL,
    seat_fare_inr     DECIMAL(10,2) NOT NULL,
    allocation_status VARCHAR(20)   NOT NULL,
    -- Stored generated columns: 1 for active allocations, NULL for released/expired rows.
    -- MySQL UNIQUE permits multiple NULLs, preserving audit history while preventing
    -- duplicate active seat holds and multiple active seats per passenger.
    active_flag           TINYINT       AS (
        CASE WHEN allocation_status IN ('HELD', 'CONFIRMED') THEN 1 ELSE NULL END
    ) STORED,
    active_passenger_flag TINYINT       AS (
        CASE WHEN allocation_status IN ('HELD', 'CONFIRMED') THEN 1 ELSE NULL END
    ) STORED,
    PRIMARY KEY (id),
    CONSTRAINT uk_bseats_active_passenger UNIQUE (passenger_id, active_passenger_flag),
    CONSTRAINT uk_bseats_active_seat UNIQUE (schedule_id, seat_id, active_flag),
    CONSTRAINT fk_bseats_booking FOREIGN KEY (booking_id) REFERENCES bookings (id),
    CONSTRAINT fk_bseats_booking_schedule FOREIGN KEY (booking_id, schedule_id)
        REFERENCES bookings (id, schedule_id),
    CONSTRAINT fk_bseats_booking_passenger FOREIGN KEY (booking_id, passenger_id)
        REFERENCES booking_passengers (booking_id, id),
    CONSTRAINT fk_bseats_schedule_bus FOREIGN KEY (schedule_id, bus_id)
        REFERENCES bus_schedules (id, bus_id),
    CONSTRAINT fk_bseats_seat_bus FOREIGN KEY (seat_id, bus_id)
        REFERENCES seats (id, bus_id),
    CONSTRAINT chk_bseats_fare_non_negative CHECK (seat_fare_inr >= 0),
    CONSTRAINT chk_bseats_status CHECK (allocation_status IN ('HELD', 'CONFIRMED', 'RELEASED', 'EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_bseats_booking ON booking_seats (booking_id);
