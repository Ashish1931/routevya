# Phase 3 Technical Design — Schema, APIs, Seat Safety & Testing

> **Status:** Backend Phases **3A–3H are completed and merged into `development` (`9e756cd`)**:
> - **Phase 3A** (`8942c53`, PR #2): Database foundation (`V2__create_booking_schema.sql`, 9 MySQL 8.4 tables, composite FKs, generated active flags, UTC `Clock`).
> - **Phase 3B** (`9d090f0`, PR #3): Bus search and discovery APIs (`GET /api/v1/cities`, `/routes`, `/buses/search`, `/buses/{id}`).
> - **Phase 3C** (`163e673`, PR #4): Read-only seat map & availability API (`GET /api/v1/schedules/{scheduleId}/seats`) and startup-only `DevSampleScheduleRefresher`.
> - **Phase 3D** (`85e1683`, PR #5): Booking drafts & 15-minute seat holds (`POST /api/v1/bookings/drafts`, lock-first `PESSIMISTIC_WRITE`, 3-attempt collision retry, `X-Booking-Token` header-only CSPRNG delivery).
> - **Phase 3E** (`d03e879`, PR #6): Read-only booking draft retrieval (`GET /api/v1/bookings/current`, masked PII, generic `404`, `Cache-Control: no-store`).
> - **Phase 3F** (`56229d6`, PR #7): Production-safe logging, bounded per-IP rate limiting, and `FOR UPDATE SKIP LOCKED` booking-expiry sweep.
> - **Phase 3G** (`263cbaa`, PR #8 & `ab960c7`, PR #9): Payment & booking confirmation ADR ([PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md)) and 8 owner-selected product/business decisions ([PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md)).
> - **Phase 3H** (`9e756cd`, PR #10): Simulated payment & authoritative booking confirmation (`V3__create_payment_schema.sql`, `PaymentProviderAdapter`, non-prod `SimulatedSandboxPaymentProvider`, `PaymentSafetyGuard`, `POST/GET /api/v1/bookings/current/payments`, signed HMAC webhook `POST /api/v1/payments/webhooks/{provider}` with duplicate payload-digest quarantine & race-safe locking, late-capture `REFUND_PENDING`, webhook rate limiting & body-size cap, SpringDoc disabled in `prod`).
>
> **Remaining scope (not implemented):** Real payment gateway integration, real refund payout execution, customer/operator cancellation workflows, seat-hold renewal, customer accounts, frontend booking & simulated checkout UI (**Phase 4**), and Open Agentic Web integration (**Phase 5**).

## Confirmed Decisions

| Decision | Status | Details |
| --- | --- | --- |
| Local MySQL 8.4 verification | **Completed locally** | `routevya_app` (DML) and `routevya_migrator` (DDL) authenticated; Flyway `V1` applied to `bus_booking_db`; Spring Boot connected; `/api/v1/health` returned `status: UP`, `database.status: UP`, `product: MySQL`. |
| GitHub Actions CI | **Verified passing** | Both `Frontend (Typecheck & Build)` and `Backend (Java 17 & Tests)` passed on PR #1. |
| Opaque booking reference | **Approved in principle** | Subject to high-entropy CSPRNG token implementation, hash-at-rest storage, and no sequential numeric ID exposure (see Section C). |
| Draft hold duration | **15 minutes (configurable)** | `app.booking.draft-hold-duration` (default `PT15M`). |
| Sample data isolation | **Development profile only** | `classpath:db/seed` loaded exclusively when `SPRING_PROFILES_ACTIVE=dev`. |

---

## A. Relational Database Schema

Target engine: **MySQL 8.4 (InnoDB, `utf8mb4` / `utf8mb4_unicode_ci`)**, managed by Flyway (`routevya_migrator`). Runtime DML uses `routevya_app` (`SELECT, INSERT, UPDATE, DELETE` only).

### Entity-Relationship Diagram

```mermaid
erDiagram
    cities ||--o{ bus_routes : "origin_city_id"
    cities ||--o{ bus_routes : "destination_city_id"
    bus_operators ||--o{ buses : "operator_id"
    buses ||--o{ seats : "bus_id"
    buses ||--o{ bus_schedules : "bus_id"
    bus_routes ||--o{ bus_schedules : "route_id"
    bus_schedules ||--o{ bookings : "schedule_id"
    bookings ||--|{ booking_passengers : "booking_id"
    bookings ||--|{ booking_seats : "booking_id"
    booking_passengers ||--|| booking_seats : "(booking_id, passenger_id)"
    seats ||--o{ booking_seats : "(bus_id, seat_id)"
    bus_schedules ||--o{ booking_seats : "(schedule_id, bus_id)"

    cities {
        bigint id PK
        varchar code UK
        varchar name
        varchar state
        boolean is_active
    }
    bus_operators {
        bigint id PK
        varchar code UK
        varchar name
        varchar support_note
        boolean is_sample
    }
    buses {
        bigint id PK
        bigint operator_id FK
        varchar registration_code UK
        varchar model_name
        varchar bus_type
        int total_seats
        varchar amenities_json
        boolean is_sample
    }
    bus_routes {
        bigint id PK
        bigint origin_city_id FK
        bigint destination_city_id FK
        int approx_distance_km
        int approx_duration_minutes
        boolean is_active
        boolean is_sample
    }
    bus_schedules {
        bigint id PK
        bigint route_id FK
        bigint bus_id FK
        date service_date
        datetime departure_at_utc
        datetime arrival_at_utc
        decimal base_fare_inr
        varchar status
        boolean is_sample
    }
    seats {
        bigint id PK
        bigint bus_id FK
        varchar seat_code
        varchar deck
        varchar seat_type
        int row_num
        int col_num
    }
    bookings {
        bigint id PK
        varchar display_code UK
        char access_token_hash UK
        bigint schedule_id FK
        varchar status
        varchar contact_email
        varchar contact_phone
        decimal total_amount_inr
        datetime created_at_utc
        datetime expires_at_utc
        boolean is_sample
    }
    booking_passengers {
        bigint id PK
        bigint booking_id FK
        varchar full_name
        int age
        varchar gender
    }
    booking_seats {
        bigint id PK
        bigint booking_id FK
        bigint schedule_id FK
        bigint bus_id FK
        bigint seat_id FK
        bigint passenger_id FK
        decimal seat_fare_inr
        varchar allocation_status
        tinyint active_flag
    }
```

### Entity Specifications & Integrity Constraints

| Table | Purpose | PK / FKs | Key Fields, Unique Keys & Constraints | Indexes |
| --- | --- | --- | --- | --- |
| `cities` | Intercity origin/destination catalog | PK `id` | `code` (`UNIQUE`, e.g. `PNQ`), `name` (`NOT NULL`), `state`, `is_active` | `UNIQUE(code)`, `idx_cities_name` |
| `bus_operators` | Bus operators (clearly synthetic sample records initially) | PK `id` | `code` (`UNIQUE`), `name` (`NOT NULL`), `support_note`, `is_sample` (`DEFAULT TRUE`) | `UNIQUE(code)` |
| `buses` | Coach definitions belonging to operators | PK `id`, FK `operator_id` → `bus_operators.id` | `registration_code` (`UNIQUE`, synthetic), `model_name`, `bus_type` (`AC_SLEEPER`, `NON_AC_SLEEPER`, `AC_SEATER`, `NON_AC_SEATER`), `total_seats` (`> 0`), `amenities_json`, `is_sample` | `idx_buses_operator_type` |
| `bus_routes` | Directed intercity corridors | PK `id`, FKs `origin_city_id`, `destination_city_id` → `cities.id` | `approx_distance_km` (`> 0`), `approx_duration_minutes` (`> 0`), `CHECK (origin_city_id <> destination_city_id)`, `UNIQUE(origin_city_id, destination_city_id)`, `is_sample` | `UNIQUE(origin_city_id, destination_city_id)` |
| `bus_schedules` | Scheduled departures for a route + bus on an IST `service_date` | PK `id`, FKs `route_id`, `bus_id` | `service_date` (`DATE`, local `Asia/Kolkata`), `departure_at_utc`, `arrival_at_utc` (`DATETIME(3)`, `CHECK arrival_at_utc > departure_at_utc`), `base_fare_inr` (`DECIMAL(10,2) >= 0`), `status` (`SCHEDULED`, `CANCELLED`), `is_sample`, **`UNIQUE(id, bus_id)`** (target for composite FK from `booking_seats`) | `idx_schedules_route_date(route_id, service_date, status)`, `UNIQUE(id, bus_id)` |
| `seats` | Physical seat layout of a bus | PK `id`, FK `bus_id` | `seat_code` (e.g. `L1`, `U4`), `deck` (`LOWER`, `UPPER`), `seat_type` (`SEATER`, `SLEEPER`), `row_num`, `col_num`, `UNIQUE(bus_id, seat_code)`, **`UNIQUE(id, bus_id)`** (target for composite FK from `booking_seats`) | `UNIQUE(bus_id, seat_code)`, `UNIQUE(id, bus_id)` |
| `bookings` | Draft reservations (no payment or auto-confirmation in Phase 3) | PK `id`, FK `schedule_id` | **`display_code`** (`UNIQUE`, short human-friendly label, **NOT** an access credential), **`access_token_hash`** (`CHAR(64) NOT NULL UNIQUE`, SHA-256 hex digest of the 256-bit opaque access token), `status` (`DRAFT`, `EXPIRED`, `CANCELLED`, future `CONFIRMED`), `contact_email`, `contact_phone`, `total_amount_inr`, `created_at_utc` (`DATETIME(3)`), `expires_at_utc` (`DATETIME(3)`), `CHECK (expires_at_utc > created_at_utc)`, `is_sample` | `UNIQUE(display_code)`, `UNIQUE(access_token_hash)`, `idx_bookings_status_expiry(status, expires_at_utc)` |
| `booking_passengers` | Travelers attached to a booking draft | PK `id`, FK `booking_id` | `full_name` (`NOT NULL`), `age` (`CHECK 1..120`), `gender` (`MALE`, `FEMALE`, `OTHER`, `PREFER_NOT_TO_SAY`), **`UNIQUE(booking_id, id)`** (target for composite FK from `booking_seats`) | `UNIQUE(booking_id, id)` |
| `booking_seats` | Per-seat allocation linking booking, schedule, seat, and passenger | PK `id`, composite FKs below | `seat_fare_inr` (`DECIMAL(10,2)`), `allocation_status` (`HELD`, `CONFIRMED`, `RELEASED`, `EXPIRED`), `active_flag` (nullable generated column: `1` when `allocation_status IN ('HELD','CONFIRMED')`, else `NULL`) | See constraints below |

### Composite Integrity Constraints on `booking_seats`

1. **Same-booking passenger ownership:**
   ```sql
   CONSTRAINT fk_bseats_booking_passenger
     FOREIGN KEY (booking_id, passenger_id)
     REFERENCES booking_passengers (booking_id, id)
   ```
   Guarantees at the **database level** that a passenger assigned to a seat belongs to the **exact same booking** as the `booking_seats` row—impossible to cross-link a passenger from Booking A onto Booking B.
2. **One active seat per passenger (history preserved):**
   ```sql
   active_passenger_flag TINYINT AS (
     CASE WHEN allocation_status IN ('HELD', 'CONFIRMED') THEN 1 ELSE NULL END
   ) STORED,
   CONSTRAINT uk_bseats_active_passenger UNIQUE (passenger_id, active_passenger_flag)
   ```
   Guarantees a passenger cannot hold two active seats simultaneously while permitting released/expired historical rows and clean seat reassignment.
3. **Booking-seat schedule consistency:**
   ```sql
   -- On bookings:
   CONSTRAINT uk_bookings_id_schedule UNIQUE (id, schedule_id)
   -- On booking_seats:
   CONSTRAINT fk_bseats_booking_schedule
     FOREIGN KEY (booking_id, schedule_id)
     REFERENCES bookings (id, schedule_id)
   ```
   Prevents a booking for Schedule A from referencing a seat allocation on Schedule B (even when both schedules share the same bus).
3. **Seat belongs to the schedule's bus:**
   ```sql
   CONSTRAINT fk_bseats_schedule_bus
     FOREIGN KEY (schedule_id, bus_id)
     REFERENCES bus_schedules (id, bus_id),
   CONSTRAINT fk_bseats_seat_bus
     FOREIGN KEY (seat_id, bus_id)
     REFERENCES seats (id, bus_id)
   ```
   Guarantees at the database level that a seat from Bus X can never be reserved on a schedule operated by Bus Y.
4. **No duplicate active seat per schedule:**
   ```sql
   active_flag TINYINT AS (
     CASE WHEN allocation_status IN ('HELD', 'CONFIRMED') THEN 1 ELSE NULL END
   ) STORED,
   CONSTRAINT uk_bseats_active_seat UNIQUE (schedule_id, seat_id, active_flag)
   ```
   MySQL 8.4 enforces `UNIQUE` on non-`NULL` values while permitting multiple `NULL` rows, so released/expired allocations keep full audit history while preventing any double-booking.

*(Flyway migration account `routevya_migrator` uses `SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES` — no `DROP` needed for these additive tables.)*

---

## B. Time & Timezone Strategy

> **Alignment status (completed in Phase 3A):** [application.yml](../backend/src/main/resources/application.yml) now sets `hibernate.jdbc.time_zone: UTC`, `hibernate.timezone.default_storage: NORMALIZE_UTC`, and JDBC `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`, and `BusBookingApplication.ensureUtcDefaultTimezone()` forces UTC before Connector/J initializes so expiry logic is immune to server locale or DST differences.

1. **Storage (`DATETIME(3)` in UTC):**
   - Use **`DATETIME(3)`** (not `TIMESTAMP`) for `departure_at_utc`, `arrival_at_utc`, `created_at_utc`, and `expires_at_utc`.
   - Why `DATETIME(3)`? MySQL `TIMESTAMP` silently converts between session timezone and UTC on every read/write and hits the year-2038 limit. `DATETIME(3)` stores exact millisecond UTC wall-clock values without implicit server-timezone conversion.
2. **Application-layer UTC enforcement:**
   - Inject a `Clock` bean (`Clock.systemUTC()`) into services—never call `LocalDateTime.now()` or rely on host JVM timezone.
   - Set `spring.jpa.properties.hibernate.jdbc.time_zone=UTC` and JDBC `connectionTimeZone=UTC` (with `forceConnectionTimeZoneToSession=true` for MySQL Connector/J 9.x) so every `Instant` persisted/read is strictly UTC.
   - Use `Instant` (serialized as ISO-8601 UTC with trailing `Z`, e.g., `2026-12-24T09:15:00Z`) in Java entities and DTOs.
3. **Expiry comparisons:**
   - In Java: `expiresAt.isBefore(Instant.now(clock))` / `<=`.
   - In SQL: **`expires_at_utc <= UTC_TIMESTAMP(3)`** (never `NOW()`).
4. **Local travel dates & display:**
   - `bus_schedules.service_date` (`DATE`) represents the traveler-facing local date in **`Asia/Kolkata`** (e.g., searching "Pune to Mumbai on `2026-12-24`" matches departures whose `Asia/Kolkata` local date is `2026-12-24`).
   - API responses include UTC `Instant` timestamps alongside `displayTimezone: "Asia/Kolkata"` so clients format times accurately without guessing.

---

## C. Secure Booking References & Retrieval (No Sequential IDs)

Short human-readable references like `RV-DRAFT-8F3K2P` carry only ~30 bits of entropy—easy to brute-force or enumerate. They must **never** be treated as access credentials.

### Two-Identifier Pattern

| Identifier | Format / Generation | Stored As | Purpose |
| --- | --- | --- | --- |
| **`display_code`** | e.g., `RV-D-8F3K2P` (short, Crockford Base32) | Plaintext (`UNIQUE`) | Shown in UI/receipts for human support reference only. **Cannot** retrieve booking details. |
| **`access_token`** | **32 bytes (256 bits)** from `java.security.SecureRandom`, encoded as URL-safe Base64 without padding (43 chars) | **SHA-256 hex digest only** in `access_token_hash CHAR(64) UNIQUE` | Opaque bearer capability required to retrieve a draft booking until user accounts/authentication exist. |

### Collision, Enumeration & Exposure Controls

1. **Collision prevention (implemented in Phase 3D):** 256 bits of CSPRNG entropy yields a negligible collision probability (~2⁻¹²⁸ birthday bound); `UNIQUE(access_token_hash)` and `UNIQUE(display_code)` catch any theoretical collision at insert time. The non-transactional coordinator (`BookingDraftService`) invokes `BookingDraftAttemptService.createDraftAttempt(...)` (`@Transactional(propagation = Propagation.REQUIRES_NEW)`) and retries up to **3 attempts** with fresh identifiers **only** on `uk_bookings_display_code` or `uk_bookings_access_token_hash` violations. Failed attempts roll back completely (zero partial rows, no token returned). Seat conflicts, validation errors, FK violations, and unrelated integrity errors fail immediately without retry; 3 consecutive collisions return `409 Conflict` (`BOOKING_CONFLICT`).
2. **Enumeration resistance:** Random 256-bit tokens cannot be sequentially walked or guessed. Numeric primary key `bookings.id` is **never** exposed in URLs, JSON payloads, or error messages.
3. **Hash-at-rest:** Only `SHA-256(access_token)` is stored in MySQL (`access_token_hash`). Even a read-only SQL dump cannot replay active booking retrieval tokens.
4. **Constant-time verification:** Compare hashes using `MessageDigest.isEqual(...)` (and query by exact indexed SHA-256 hash).
5. **Returned once (implemented in Phase 3D):** The plaintext `access_token` is returned **only once** in the **`X-Booking-Token` response header** (with `Cache-Control: no-store`) of `POST /api/v1/bookings/drafts` — never inside JSON response bodies, URLs, or logs. Subsequent reads never re-emit it.
6. **Transport & log hygiene (avoiding URL leakage):**
   - **Preferred endpoint:** `POST /api/v1/bookings/lookup` (or `GET /api/v1/bookings/current`) accepting the token in the **`X-Booking-Token`** HTTP header rather than the URL path, because URL paths are routinely recorded in reverse-proxy logs, browser history, and `Referer` headers.
   - Do **not** log `X-Booking-Token`, request bodies containing PII, or query strings containing tokens.
   - Return identical `404 Not Found` (generic `"Booking not found."`) for nonexistent tokens and malformed tokens.
7. **PII minimization (before authentication exists):**
   - No listing endpoint (`GET /api/v1/bookings` is intentionally **not** exposed).
   - Return **masked contact fields** on retrieval (e.g., `a***@example.com`, `******0000`) and omit unnecessary personal details until proper user authentication/authorization is added.
   - Per-IP rate limiting on booking creation (`5/min/IP`) and retrieval (`30/min/IP`) is implemented in Phase 3F via bounded in-memory limiters (`app.rate-limit.*`, per-JVM scope; see `docs/SECURITY.md`). Multi-instance production deployments should evaluate distributed gateway/Redis limiting.

---

## D. REST API Design

All responses use typed Java record DTOs (never JPA entities). Errors return consistent JSON (`timestamp`, `status`, `error`, `message`, optional `details`).

| Method & Path | Purpose | Query / Header / Body | Status Codes |
| --- | --- | --- | --- |
| `GET /api/v1/cities` | List active cities (optional prefix filter) | `?q=` | `200` |
| `GET /api/v1/routes` | List active routes with city DTOs | `?origin=&destination=` | `200` |
| `GET /api/v1/buses/search` | Search scheduled buses by IST `service_date` | `?origin=PNQ&destination=BOM&date=2026-12-24&busType=&maxFare=&sort=fare_asc&page=0&size=20` | `200`, `400` |
| `GET /api/v1/buses/{id}` | Bus & operator details, amenities, seat summary | Path `{id}` | `200`, `404` |
| `GET /api/v1/schedules/{id}/seats` | Schedule seat map (`AVAILABLE`, `HELD`, `BOOKED`) | Path `{id}` | `200`, `400`, `404`, `409` |
| `POST /api/v1/bookings/drafts` | Create time-limited booking **draft** (`expires_at_utc = now + draftHoldDuration`) | JSON body | `201`, `400`, `404`, `409`, `429` |
| `GET /api/v1/bookings/current` | Retrieve single draft via opaque token (no numeric ID, masked PII, `Cache-Control: no-store`) | Header `X-Booking-Token: <43-char-token>` | `200`, `400`, `404`, `409`, `410`, `429` |

*(If a REST path form `GET /api/v1/bookings/{opaqueToken}` is ever considered for compatibility, document proxy/history logging trade-offs explicitly and keep `X-Booking-Token` as the primary secure design.)*

### Example Request: `POST /api/v1/bookings/drafts` (Illustrative)

```json
{
  "scheduleId": 101,
  "contactEmail": "traveler@example.com",
  "contactPhone": "+919000000000",
  "passengers": [
    {
      "seatId": 12,
      "fullName": "Asha Kulkarni",
      "age": 29,
      "gender": "FEMALE"
    }
  ]
}
```

### Example Response: `201 Created` (Matches `BookingDraftResponse`)

Response headers:
- `X-Booking-Token: <43-char-token>` *(returned once; never included in the JSON body, URLs, or logs)*
- `Cache-Control: no-store`

```json
{
  "displayCode": "RV-D-8F3K2P",
  "status": "DRAFT",
  "dataMode": "SAMPLE",
  "isSample": true,
  "scheduleId": 101,
  "serviceDate": "2027-01-10",
  "displayTimezone": "Asia/Kolkata",
  "departureAtUtc": "2027-01-10T01:30:00Z",
  "arrivalAtUtc": "2027-01-10T05:00:00Z",
  "totalAmountInr": 650.00,
  "createdAtUtc": "2027-01-05T19:00:00Z",
  "expiresAtUtc": "2027-01-05T19:15:00Z",
  "holdDurationSeconds": 900,
  "seats": [
    {
      "seatId": 12,
      "seatCode": "L4",
      "deck": "LOWER",
      "seatType": "SLEEPER",
      "passengerName": "Asha Kulkarni",
      "fareInr": 650.00
    }
  ],
  "confirmationRequired": true,
  "note": "Booking draft only. Not confirmed and no payment processed. Store X-Booking-Token safely."
}
```

### Example Response: `GET /api/v1/bookings/current` (Implemented in Phase 3E — Masked PII, No Internal IDs)

```json
{
  "displayCode": "RV-D-8F3K2P",
  "status": "DRAFT",
  "dataMode": "SAMPLE",
  "isSample": true,
  "serviceDate": "2027-01-10",
  "displayTimezone": "Asia/Kolkata",
  "departureAtUtc": "2027-01-10T01:30:00Z",
  "arrivalAtUtc": "2027-01-10T05:00:00Z",
  "createdAtUtc": "2027-01-05T19:00:00Z",
  "expiresAtUtc": "2027-01-05T19:15:00Z",
  "holdDurationSeconds": 900,
  "totalAmountInr": 699.00,
  "contactEmailMasked": "a***@example.com",
  "contactPhoneMasked": "******3210",
  "seats": [
    {
      "seatCode": "L1",
      "deck": "LOWER",
      "seatType": "SLEEPER",
      "allocationStatus": "HELD",
      "passengerName": "Asha Kulkarni",
      "fareInr": 699.00
    }
  ],
  "confirmationRequired": true,
  "note": "Booking draft only. Not confirmed and no payment processed."
}
```

**Validation rules:**
- `origin` and `destination` must differ; `date` must be today or future in `Asia/Kolkata`.
- `passengers`: 1 to 6 per draft; no duplicate `seatId` values in the same request.
- Every `seatId` must belong to `schedule.bus_id` (enforced in both service logic **and** composite FK).
- Server recomputes `totalAmountInr` exclusively from database `base_fare_inr`.

---

## E. Seat Concurrency & Draft Expiry Walkthrough

### Dual Defense (Locking + Unique Constraint)

1. **Inside `BookingDraftAttemptService.createDraftAttempt(...)` (`@Transactional(propagation = Propagation.REQUIRES_NEW)`):**
   - Uses the database's default transaction isolation (MySQL 8.4 InnoDB `REPEATABLE READ` — isolation is **not** explicitly overridden to `READ_COMMITTED` in code).
   - **Lock first (before any ordinary read):** Acquires an exclusive row lock on the target `bus_schedules` row via **`SELECT ... FOR UPDATE` (`LockModeType.PESSIMISTIC_WRITE`, `jakarta.persistence.lock.timeout = 5000`)** so no earlier read can establish a stale snapshot.
   - *(Consistent lock ordering: when locking multiple rows in future multi-schedule features, always lock in ascending primary-key order to prevent deadlocks.)*
2. **Reconcile stale allocations lazily on the target schedule (inside the same locked transaction):**
   - Mark `bookings` with `status = 'DRAFT' AND expires_at_utc <= nowUtc` as `EXPIRED` and flush.
   - Load all stale active allocations (`HELD` or `CONFIRMED`) whose parent booking is `EXPIRED` or `CANCELLED`, transition them to `EXPIRED` (for `EXPIRED` bookings) or `RELEASED` (for `CANCELLED` bookings), and flush so MySQL updates stored generated `active_flag` and `active_passenger_flag` to `NULL`.
   - Leave genuinely `CONFIRMED` bookings (`bookings.status = 'CONFIRMED'`) and active non-expired `DRAFT` holds untouched.
3. **Validate & persist atomically:**
   - Re-check `schedule.status == 'SCHEDULED'`, departure in the future, active route/cities, seat-layout consistency (`bus.totalSeats == physicalSeats.size()`), distinct `seatId` values belonging to `schedule.bus_id`, and fresh active allocations (`allocation_status IN ('HELD', 'CONFIRMED')`).
   - Insert `bookings` (`DRAFT`, `created_at_utc = nowUtc`, `expires_at_utc = nowUtc + app.booking.draft-hold-duration`), `booking_passengers`, and `booking_seats` (`HELD`), then flush before returning the token.
4. **Concurrent request timeline (Requests A & B both want Seat `12` on Schedule `101`):**
   - `T1`: Transaction A acquires `PESSIMISTIC_WRITE` lock on `bus_schedules.id = 101` as its first query.
   - `T2`: Transaction B hits `SELECT ... FOR UPDATE` on `bus_schedules.id = 101` and **waits** (bounded lock timeout `5000ms`).
   - `T3`: Transaction A validates Seat `12` is free, inserts `booking_seats (schedule_id=101, seat_id=12, allocation_status='HELD', active_flag=1)`, commits, and releases the lock → returns **`201 Created`**.
   - `T4`: Transaction B acquires the lock, performs fresh locking/current reads after Transaction A commits, sees Seat `12` already has an active `HELD` allocation, rolls back → returns **`409 Conflict`** (`SEAT_ALREADY_UNAVAILABLE` or `BOOKING_CONFLICT`).
   - **Safety net:** Even if a competing write bypassed the schedule lock (e.g., manual script or bug), **`UNIQUE(schedule_id, seat_id, active_flag)`** rejects the second insert at the MySQL storage engine level; Spring maps `DataIntegrityViolationException` to **`409 Conflict`** (`BOOKING_CONFLICT`).
5. **Human confirmation & payment boundary:** Phase 3D stops strictly at `DRAFT`; Phase 3F adds production-safe logging, per-IP rate limiting, and a deadlock-free scheduled expiry sweep (`FOR UPDATE SKIP LOCKED` in ascending `schedule_id` order, preserving lazy reconciliation as defense-in-depth). Phase 3G documents the payment & confirmation architecture in [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md), and **Phase 3H (PR #10, `9e756cd`) implements** simulated payment (`SIMULATED` non-prod only), signed HMAC webhooks, duplicate payload-digest quarantine, three-transaction lock-first `BookingConfirmationService` (`bus_schedules → payment_events`), and late-capture `REFUND_PENDING`. Real payment gateways, cancellation workflows, real refund payouts, seat-hold renewal, frontend booking wiring (**Phase 4**), and Open Agentic Web integration (**Phase 5**) remain deferred.

### Phase 3D Stale-Allocation Reconciliation Requirement

Phase 3C (`GET /api/v1/schedules/{scheduleId}/seats`) is strictly **read-only**: it treats stale `HELD`/`CONFIRMED` allocations belonging to `EXPIRED` or `CANCELLED` bookings (and `DRAFT` holds with `expires_at_utc <= nowUtc`) as `AVAILABLE` in the API snapshot without modifying database rows.

However, in MySQL 8.4 (`V2__create_booking_schema.sql`), the stored generated columns **`active_flag`** and **`active_passenger_flag`** remain `1` for as long as `booking_seats.allocation_status` is `HELD` or `CONFIRMED`. Consequently, `UNIQUE(schedule_id, seat_id, active_flag)` and `UNIQUE(passenger_id, active_passenger_flag)` will continue rejecting new active allocations until stale rows are updated.

Therefore, **Phase 3D booking-draft creation MUST:**
1. Transition all stale active allocations (`HELD` **or** `CONFIRMED`) belonging to expired `DRAFT` bookings (`expires_at_utc <= nowUtc`) or already-`EXPIRED` bookings to `EXPIRED`.
2. Transition all stale active allocations (`HELD` **or** `CONFIRMED`) belonging to `CANCELLED` bookings to `RELEASED` so they never block future seat assignments.
3. Perform stale-allocation reconciliation and new seat allocation inside the **same safe transaction** (before inserting new holds), flushing updates so MySQL flips `active_flag` and `active_passenger_flag` to `NULL`.
4. Leave genuinely `CONFIRMED` bookings (`bookings.status = 'CONFIRMED'`) and active non-expired `DRAFT` holds untouched.
5. Keep the MySQL `UNIQUE` constraints on `active_flag` and `active_passenger_flag` as the final storage-engine guard against duplicate active seat allocations and handle concurrent requests atomically (`PESSIMISTIC_WRITE` lock + `409 Conflict` mapping).

---

## F. Sample Data Separation

- Schema migrations live in `backend/src/main/resources/db/migration/` (`V2__create_booking_schema.sql`).
- Demonstration seed data lives separately in `backend/src/main/resources/db/seed/` and loads **only** when `SPRING_PROFILES_ACTIVE=dev` via `spring.flyway.locations` so production **never** loads synthetic routes or schedules.
- All sample operators are clearly synthetic (e.g., `Routevya Demo Express`, `Sample Western Coach`), `is_sample = TRUE`, and every API response includes `dataMode: "SAMPLE"`. No real operator names, live fares, ratings, or passenger counts are fabricated.

---

## G. Testing Strategy

1. **Token & crypto unit tests:** Entropy length (32 bytes / 43 chars), SHA-256 deterministic hashing, plaintext never persisted, `display_code` rejected as retrieval credential, masked PII formatting.
2. **Entity & validation tests:** Bean Validation, date rules in `Asia/Kolkata`, duplicate `seatId` rejection, `1..6` passenger cap.
3. **Repository & constraint tests (real MySQL 8.4):**
   - Cross-booking passenger assignment rejected by `fk_bseats_booking_passenger`.
   - Duplicate active seat for same passenger rejected by `uk_bseats_active_passenger`.
   - Wrong-bus seat rejected by `fk_bseats_seat_bus` / `fk_bseats_schedule_bus`.
   - Duplicate active seat rejected by `uk_bseats_active_seat`; expired seat (`active_flag = NULL`) can be re-held.
4. **Time & expiry tests:** Fixed `Clock` testing boundary cases (`now == expiresAt - 1ms` still valid; `now == expiresAt` expired) regardless of host JVM timezone.
5. **Service unit tests (Mockito):** Server-side fare calculation ignoring client values, expired-draft release, `409 Conflict` mapping.
6. **Controller / API tests (`MockMvc`):** `200`/`201`/`400`/`404`/`409`/`410`, `X-Booking-Token` header-only delivery and `Cache-Control: no-store` on all retrieval outcomes (including `500`), masked contact fields, no numeric `id` in response, and no sensitive header logging.
7. **Concurrency integration test (real MySQL 8.4 — implemented in `MySqlSchemaIntegrationTest`):** Two concurrent threads calling `createDraft` for the same `(schedule_id, seat_id)` — assert **exactly one success** and **exactly one conflict**, with exactly one `active_flag = 1` row.

---

## H. Remaining Risks & Pre-Phase-3 Notes

1. **No user authentication yet:** Anyone holding a valid 256-bit `access_token` can view that single draft (with masked contact details) until it expires. Keep tokens out of URL paths/logs and add rate limiting before public launch.
2. **UTC timezone standardization (completed):** `application.yml`, JDBC `connectionTimeZone=UTC`, Hibernate `hibernate.jdbc.time_zone=UTC`, `BusBookingApplication.ensureUtcDefaultTimezone()`, and injected `Clock.systemUTC()` standardize storage and expiry in UTC while `service_date` and display times use `Asia/Kolkata`.
3. **Token storage on the client:** Browser code in later phases should avoid storing plaintext tokens in URLs or long-lived shared storage (`sessionStorage` or in-memory state preferred for ephemeral drafts).
4. **MySQL 8.4 `routevya_migrator` grants:** Current grants (`CREATE, ALTER, INDEX, REFERENCES` + DML) are sufficient for all additive Phase 3 schema migrations; if a later rollback/cleanup migration genuinely requires `DROP`, request explicit review and temporary grant rather than leaving `DROP` permanent.
5. **Lock wait timeout:** Under heavy contention on a single popular schedule, callers waiting on `SELECT ... FOR UPDATE` should receive a clean `409` / `503` retryable response instead of hanging indefinitely (configure InnoDB lock-wait timeout & exception mapping in Phase 3).
