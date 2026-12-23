# Testing Guide

## Backend Tests

Run unit tests (and Spring tests) using the Maven Wrapper:

```powershell
cd backend
.\mvnw.cmd test
```

Phase 3A backend test suites:
- `TimeConfigTest` — verifies injected `Clock` is always UTC and `TRAVEL_ZONE` is `Asia/Kolkata` even under a non-UTC JVM default timezone.
- `BusBookingApplicationTests` — boots Spring Boot `4.2.1` context on the H2 profile (`ddl-auto=create-drop`, `flyway.enabled=false` because `V2__create_booking_schema.sql` uses MySQL 8.4 `STORED` generated-column syntax).
- `HealthServiceTest` & `HealthControllerTest` — verify safe health payloads and HTTP `200`/`503` responses.
- `MySqlSchemaIntegrationTest` (enabled when `MYSQL_IT_ENABLED=true`, executed in GitHub Actions **`mysql-integration`** job against **real MySQL 8.4**) — verifies V1→V2 migration upgrade, **explicit double execution** of `R__seed_dev_sample_data.sql` (bypassing Flyway checksum cache), Hibernate `ddl-auto=validate`, all 9 tables, unique constraints, composite FKs (same-booking passenger, **booking-seat schedule consistency `fk_bseats_booking_schedule`**, wrong-bus seat), **`UNIQUE(passenger_id, active_passenger_flag)`** (rejects duplicate active seat, allows reassignment after expiry with history preserved), generated `active_flag` release & re-hold audit retention, UTC `DATETIME(3)` / `LocalDate` round-trip under `-Duser.timezone=Asia/Kolkata`, and repository queries using the DML-only `routevya_app` account.

## Frontend Checks

```powershell
cd frontend
npm run typecheck
npm run build
```

Component and end-to-end tests will be expanded as UI pages and booking APIs are implemented in Phases 2–4.
