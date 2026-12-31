# Database Design

## Strategy

- **Engine:** MySQL 8.4 Community Server (`utf8mb4` / `utf8mb4_unicode_ci`, InnoDB).
- **Host / Connection Path:** `127.0.0.1:3306` TCP consistently across `scripts/setup-local-mysql.ps1`, MySQL account host definitions, and Spring Boot JDBC URLs (avoids Windows IPv4/IPv6 `localhost` resolution mismatches).
- **Privilege Separation:**
  - `routevya_app`@`127.0.0.1` (runtime datasource): **DML only** — `SELECT, INSERT, UPDATE, DELETE` on `bus_booking_db.*` (zero DDL).
  - `routevya_migrator`@`127.0.0.1` (Flyway migrations only): `SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES` on `bus_booking_db.*` (no `DROP`, no `TRIGGER`, no global admin privileges).
- **Local Setup Script:** Run `.\scripts\setup-local-mysql.ps1` (uses ACL-protected temporary `--defaults-extra-file` option files deleted in `finally`, never uses deprecated `MYSQL_PWD`, never passes passwords on CLI, and preserves existing passwords unless `-RotatePasswords` is explicitly passed and confirmed).
- **Migrations:** Flyway SQL scripts located at `backend/src/main/resources/db/migration/`.
- **Hibernate Mode:** `spring.jpa.hibernate.ddl-auto=validate` (no implicit schema mutation).

## Phase 1 Baseline Migration (Verified on MySQL 8.4)

`V1__init_baseline.sql` has been applied to local MySQL 8.4 (`bus_booking_db`) via `routevya_migrator` and creates:

| Table | Columns | Purpose |
| --- | --- | --- |
| `platform_metadata` | `meta_key` (PK), `meta_value`, `updated_at` | Verifies Flyway execution and tracks `schema_phase` and `data_mode` (`SAMPLE`) |

## Planned Phase 3 Domain Tables

## Phase 3A Schema Migration (`V2__create_booking_schema.sql`)

Preserves `V1__init_baseline.sql` unchanged and adds all 9 InnoDB `utf8mb4` tables:
- `cities`, `bus_operators`, `buses`, `bus_routes`, `bus_schedules`, `seats`, `bookings`, `booking_passengers`, `booking_seats`

Key integrity guarantees enforced at MySQL 8.4 level:
- `DECIMAL(10,2)` for INR amounts; `DATETIME(3)` UTC timestamps (`connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`, `hibernate.jdbc.time_zone=UTC`, injected `Clock.systemUTC()`).
- `service_date` (`DATE`) represents the traveler-facing `Asia/Kolkata` calendar date.
- `bus_schedules`: `UNIQUE(id, bus_id)` and `UNIQUE(bus_id, departure_at_utc)`.
- `seats`: `UNIQUE(bus_id, seat_code)` and `UNIQUE(id, bus_id)`.
- `bookings`: `display_code` (`UNIQUE`, human label only), `access_token_hash` (`CHAR(64) UNIQUE`, SHA-256 hex digest of the 256-bit CSPRNG booking token — implemented in Phase 3D/3E), and `UNIQUE(id, schedule_id)`.
- `booking_passengers`: `UNIQUE(booking_id, id)`.
- `booking_seats`:
  - Composite FK `(booking_id, schedule_id) REFERENCES bookings (id, schedule_id)` prevents assigning a seat from Schedule B to a booking created for Schedule A (even on the same bus).
  - Composite FKs `(booking_id, passenger_id)`, `(schedule_id, bus_id)`, and `(seat_id, bus_id)`.
  - Stored generated **`active_flag`** (`1` for `HELD`/`CONFIRMED`, `NULL` for `RELEASED`/`EXPIRED`) with `UNIQUE(schedule_id, seat_id, active_flag)` prevents duplicate active seat holds while keeping history.
  - Stored generated **`active_passenger_flag`** (`1` for `HELD`/`CONFIRMED`, `NULL` for `RELEASED`/`EXPIRED`) with `UNIQUE(passenger_id, active_passenger_flag)` prevents one passenger from holding multiple active seats simultaneously while preserving released/expired history and allowing seat reassignment.

## Development-Only Sample Data (`db/seed/R__seed_dev_sample_data.sql` + `DevSampleScheduleRefresher`)

- **Static catalog seed (`db/seed/R__seed_dev_sample_data.sql`):** Loaded **only** when `SPRING_PROFILES_ACTIVE=dev` (`application-dev.yml`). Production uses `classpath:db/migration` only and never loads synthetic operators, routes, buses, or schedules. Uses MySQL 8.4 row-alias / derived-table syntax (zero deprecated `VALUES()`). Because Flyway only re-runs repeatable migrations when their checksum changes (not on each new calendar day), the fixed `2026-12-28` schedules inside the SQL file serve as baseline verification records and are left untouched.
- **Rolling future schedule refresh (`DevSampleScheduleRefresher`):** Double-gated by `@Profile("dev")` and `app.sample-seed.refresh-enabled=true` (defaults to `false` in `application.yml`, enabled only in `application-dev.yml`). Runs **once at application startup** (no background scheduler; restart a long-running dev instance to roll forward its window), using the injected UTC `Clock` and `Asia/Kolkata` travel timezone to ensure future `is_sample = TRUE` schedules exist for the next `app.sample-seed.days-ahead` (default `3`) IST calendar days across all four seeded corridors (`PNQ→BOM`, `BOM→PNQ`, `PNQ→GOI`, `PNQ→BLR`). Idempotent (`existsByBus_IdAndDepartureAtUtc`), non-destructive (never deletes or modifies existing rows), and skips any inactive route, inactive origin/destination city, or non-sample catalog record.

## Phase 3H Payment Schema Migration (`V3__create_payment_schema.sql`)

Preserves `V1__init_baseline.sql` and `V2__create_booking_schema.sql` unchanged and adds 2 InnoDB `utf8mb4` tables:
- **`payments`:** `payment_ref` (`UNIQUE` stable merchant ref), `booking_id` FK, provider-scoped `UNIQUE(provider, provider_order_id)` & `UNIQUE(provider, provider_payment_id)`, `UNIQUE(booking_id, idempotency_key)` + `request_fingerprint CHAR(64)`, `amount_inr DECIMAL(10,2)` + `amount_paise BIGINT` with `CHECK (amount_paise = ROUND(amount_inr * 100))`, `currency = 'INR'`, `CHECK` on 7 statuses, and stored generated `active_attempt_flag` (`UNIQUE(booking_id, active_attempt_flag)`).
- **`payment_events`:** `UNIQUE(provider, provider_event_id)`, nullable normalized correlation fields (`payment_ref`, `provider_order_id`, `provider_payment_id`) with provider-scoped non-unique lookup indexes, nullable `payment_id` FK (stays `NULL` until Stage B verification), `payload_sha256 CHAR(64)` digest only (zero raw webhook bodies or PII), and `CHECK` on `processing_status` (`RECEIVED`, `PROCESSED`, `IGNORED`, `FAILED_NEEDS_REVIEW`).

See [PHASE_3_DESIGN.md](PHASE_3_DESIGN.md) for the ER diagram and booking-API design, [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md) for the payment & confirmation architecture, and [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md) for business decisions.
