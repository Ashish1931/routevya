# Database Design

## Strategy

- **Engine:** MySQL 8.4 Community Server (`utf8mb4` / `utf8mb4_unicode_ci`, InnoDB).
- **Local Runtime User:** Dedicated least-privilege user `routevya_app`@`localhost` scoped strictly to `bus_booking_db.*` (never use `root` at runtime). Use `scripts/setup-local-mysql.ps1` to configure `bus_booking_db`, `routevya_app`, and your local `.env` securely without exposing passwords.
- **Migrations:** Flyway SQL scripts located at `backend/src/main/resources/db/migration/`.
- **Hibernate Mode:** `spring.jpa.hibernate.ddl-auto=validate` (no implicit schema mutation).

## Phase 1 Baseline Migration

`V1__init_baseline.sql` creates:

| Table | Columns | Purpose |
| --- | --- | --- |
| `platform_metadata` | `meta_key` (PK), `meta_value`, `updated_at` | Verifies Flyway execution and tracks `schema_phase` and `data_mode` (`SAMPLE`) |

## Planned Phase 3 Domain Tables

Domain tables (`cities`, `bus_operators`, `buses`, `bus_routes`, `bus_schedules`, `seats`, `bookings`, `booking_passengers`, `booking_seats`) will be introduced in Phase 3 via versioned Flyway migrations (`V2__...`) with unique constraints and transactional locking to prevent duplicate seat reservations.
