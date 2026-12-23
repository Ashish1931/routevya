# Phase 3 Technical Design — Schema, APIs, Seat Safety & Testing

> **Status:** Design Only — **Not Implemented Yet.** Awaiting review and approval before Phase 3 development begins.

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
    booking_passengers ||--|| booking_seats : "passenger_id"
    seats ||--o{ booking_seats : "seat_id"
    bus_schedules ||--o{ booking_seats : "schedule_id"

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
        datetime departure_at
        datetime arrival_at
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
        varchar reference_code UK
        bigint schedule_id FK
        varchar status
        varchar contact_email
        varchar contact_phone
        decimal total_amount_inr
        datetime expires_at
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
        bigint seat_id FK
        bigint passenger_id FK
        decimal seat_fare_inr
        varchar allocation_status
        tinyint active_flag
    }
```

### Entity Specifications

| Table | Purpose | PK / FKs | Key Fields & Constraints | Indexes |
| --- | --- | --- | --- | --- |
| `cities` | Intercity origin/destination catalog | PK `id` | `code` (`UNIQUE`, e.g. `PNQ`), `name` (`NOT NULL`), `state`, `is_active` | `UNIQUE(code)`, `idx_cities_name` |
| `bus_operators` | Bus operators (clearly labeled fictitious sample entries initially) | PK `id` | `code` (`UNIQUE`), `name` (`NOT NULL`), `support_note`, `is_sample` (`DEFAULT TRUE`) | `UNIQUE(code)` |
| `buses` | Coach definitions belonging to operators | PK `id`, FK `operator_id` → `bus_operators.id` | `registration_code` (`UNIQUE`, synthetic e.g. `SAMPLE-BUS-01`), `model_name`, `bus_type` (`ENUM/CHECK`: `AC_SLEEPER`, `NON_AC_SLEEPER`, `AC_SEATER`, `NON_AC_SEATER`), `total_seats` (`> 0`), `amenities_json`, `is_sample` | `idx_buses_operator_type` |
| `bus_routes` | Directed intercity corridors | PK `id`, FK `origin_city_id`, `destination_city_id` → `cities.id` | `approx_distance_km` (`> 0`), `approx_duration_minutes` (`> 0`), `CHECK (origin_city_id <> destination_city_id)`, `UNIQUE(origin_city_id, destination_city_id)`, `is_sample` | `UNIQUE(origin_city_id, destination_city_id)` |
| `bus_schedules` | Scheduled departures for a route + bus on a date | PK `id`, FK `route_id`, `bus_id` | `service_date`, `departure_at`, `arrival_at` (`CHECK arrival_at > departure_at`), `base_fare_inr` (`DECIMAL(10,2) >= 0`), `status` (`SCHEDULED`, `CANCELLED`), `is_sample` | `idx_schedules_route_date(route_id, service_date, status)` |
| `seats` | Physical seat layout of a bus | PK `id`, FK `bus_id` | `seat_code` (e.g. `L1`, `U4`), `deck` (`LOWER`, `UPPER`), `seat_type` (`SEATER`, `SLEEPER`), `row_num`, `col_num`, `UNIQUE(bus_id, seat_code)` | `UNIQUE(bus_id, seat_code)` |
| `bookings` | Draft reservations (no payment or auto-confirmation in Phase 3) | PK `id`, FK `schedule_id` | `reference_code` (`UNIQUE`, e.g. `RV-DRAFT-...`), `status` (`DRAFT`, `EXPIRED`, `CANCELLED`, future `CONFIRMED`), `contact_email`, `contact_phone`, `total_amount_inr`, `expires_at`, `created_at`, `is_sample` | `UNIQUE(reference_code)`, `idx_bookings_status_expiry(status, expires_at)` |
| `booking_passengers` | Travelers attached to a booking draft | PK `id`, FK `booking_id` | `full_name` (`NOT NULL`), `age` (`CHECK 1..120`), `gender` (`MALE`, `FEMALE`, `OTHER`, `PREFER_NOT_TO_SAY`) | `idx_passengers_booking` |
| `booking_seats` | Per-seat allocation linking booking, schedule, seat, and passenger | PK `id`, FKs `booking_id`, `schedule_id`, `seat_id`, `passenger_id` | `seat_fare_inr` (`DECIMAL(10,2)`), `allocation_status` (`HELD`, `CONFIRMED`, `RELEASED`, `EXPIRED`), `active_flag` (nullable generated column: `1` when `allocation_status IN ('HELD','CONFIRMED')`, else `NULL`), **`UNIQUE(schedule_id, seat_id, active_flag)`** | `UNIQUE(schedule_id, seat_id, active_flag)`, `idx_bseats_booking` |

> **Why nullable `active_flag`?** In MySQL 8.4, `UNIQUE` indexes enforce uniqueness across non-NULL values while permitting multiple `NULL` rows. This allows a seat to be held once (`active_flag = 1`), released/expired (`active_flag = NULL`), and re-booked later without deleting audit history.

*(Flyway migration account `routevya_migrator` uses `SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES` — no `DROP` needed for these additive tables.)*

---

## B. REST API Design

All responses use typed Java record DTOs (never JPA entities). Errors use a consistent structure (`timestamp`, `status`, `error`, `message`, optional `details`).

| Method & Path | Purpose | Query / Body | Status Codes |
| --- | --- | --- | --- |
| `GET /api/v1/cities` | List active cities (optional `?q=` prefix search) | `?q=` | `200` |
| `GET /api/v1/routes` | List active routes with origin/destination city DTOs | `?origin=&destination=` | `200` |
| `GET /api/v1/buses/search` | Search available schedules | `?origin=PNQ&destination=BOM&date=2026-12-24&busType=&maxFare=&sort=fare_asc&page=0&size=20` | `200`, `400` |
| `GET /api/v1/buses/{id}` | Bus & operator details + amenities + seat layout summary | Path `{id}` | `200`, `404` |
| `GET /api/v1/schedules/{id}/seats` | Live seat map for a schedule with per-seat status (`AVAILABLE`, `HELD`, `CONFIRMED`) | Path `{id}` | `200`, `404` |
| `POST /api/v1/bookings/drafts` | Create a time-limited booking **draft** (`expires_at = now + 15m`) | JSON body (below) | `201`, `400`, `404`, `409` (seat unavailable) |
| `GET /api/v1/bookings/{id}` | Retrieve booking draft/summary (lookup by opaque `reference_code` or authorized ID) | Path `{id}` | `200`, `404` |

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

### Example Response: `201 Created` (Illustrative)

```json
{
  "referenceCode": "RV-DRAFT-8F3K2P",
  "status": "DRAFT",
  "dataMode": "SAMPLE",
  "scheduleId": 101,
  "totalAmountInr": 650.00,
  "expiresAt": "2026-12-24T09:15:00Z",
  "seats": [
    { "seatId": 12, "seatCode": "L4", "passengerName": "Asha Kulkarni", "fareInr": 650.00 }
  ],
  "confirmationRequired": true,
  "note": "Booking draft only. Not confirmed and no payment processed."
}
```

**Validation rules:**
- `origin` and `destination` must differ; `date` must be today or future (`Asia/Kolkata`).
- `passengers`: 1 to 6 per draft; no duplicate `seatId` values in the same request; every `seatId` must belong to the schedule's bus.
- Server recomputes `totalAmountInr` exclusively from database `base_fare_inr` (never trusts client-submitted prices).

---

## C. Booking Draft & Seat Safety Strategy

1. **Lazy expiry release + scheduled cleanup:** Before checking seat availability on a schedule (and via a lightweight background task in later phases), transition any `DRAFT` booking with `expires_at < NOW()` to `EXPIRED` and update its `booking_seats` rows to `allocation_status = 'EXPIRED'` (setting `active_flag = NULL` automatically).
2. **Row-level locking + unique constraint (belt & suspenders):**
   - Inside `@Transactional`, acquire a **`PESSIMISTIC_WRITE`** lock on the target `bus_schedules` row (or ordered `seats` rows by ascending `seat_id` to prevent deadlocks).
   - Re-validate `schedule.status == 'SCHEDULED'`, seats belong to `schedule.bus_id`, and no row exists in `booking_seats` with `active_flag = 1`.
   - Insert `bookings` (`status = 'DRAFT'`, `expires_at = NOW() + 15 min`), `booking_passengers`, and `booking_seats` (`allocation_status = 'HELD'`).
   - Catch `DataIntegrityViolationException` from `UNIQUE(schedule_id, seat_id, active_flag)` and map it to **HTTP `409 Conflict`** with a clear message listing the unavailable seat(s).
3. **Human confirmation boundary:** Phase 3 ends strictly at `DRAFT`. Final confirmation and payment processing remain explicitly out of scope until user approval.

---

## D. Sample Data Separation

- Schema migrations live in `backend/src/main/resources/db/migration/` (`V2__create_booking_schema.sql`).
- **Demonstration seed data** lives separately in `backend/src/main/resources/db/seed/R__sample_data.sql` (or `V3__...`), enabled **only** when `SPRING_PROFILES_ACTIVE=dev` via `spring.flyway.locations` so production **never** loads fake routes or schedules.
- All sample operator names are clearly synthetic (e.g., `Routevya Demo Express`, `Sample Western Coach`), `is_sample = TRUE`, and every API response includes `dataMode: "SAMPLE"`. No real operator trademarks, live fares, ratings, or passenger counts are fabricated.

---

## E. Testing Strategy

1. **Entity / Validation tests:** Bean Validation annotations, date rules, duplicate-seat payload rejection.
2. **Repository tests:** Queries for route/date search, seat map availability, generated `active_flag` constraint behavior.
3. **Service unit tests (Mockito):** Fare recalculation (ignoring client values), same-city rejection, expired-draft release, `409 Conflict` mapping.
4. **Controller / API tests (`MockMvc`):** HTTP status codes (`200`, `201`, `400`, `404`, `409`), DTO shape, safe error responses.
5. **Real MySQL 8.4 integration & concurrency tests:** Two concurrent threads attempting to draft the same `(schedule_id, seat_id)` — verify **exactly one succeeds (`201`)** and the other receives **`409 Conflict`**. (Can be added to a dedicated GitHub Actions job using a `mysql:8.4` service container in Phase 3.)

---

## F. Open Decisions Before Starting Phase 3

1. Confirm `GET /api/v1/bookings/{id}` should look up by **opaque `referenceCode`** (harder to enumerate than sequential numeric IDs).
2. Confirm draft hold duration (**15 minutes** recommended).
3. Confirm seed-profile separation (`classpath:db/seed` active only in `dev`).
4. Confirm local **MySQL 8.4** connectivity verification is completed using `scripts/setup-local-mysql.ps1` before writing Phase 3 migrations.
