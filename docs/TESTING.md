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
- `MySqlSchemaIntegrationTest` (enabled when `MYSQL_IT_ENABLED=true`, executed in GitHub Actions **`mysql-integration`** job against **real MySQL 8.4**) — verifies V1→V2 migration upgrade, dev seed repeatability, Hibernate `ddl-auto=validate`, all 9 tables, unique constraints, composite FKs (same-booking passenger, wrong-bus seat), `UNIQUE(passenger_id)`, generated `active_flag` release & re-hold audit retention, UTC `DATETIME(3)` round-trip under non-UTC `Asia/Kolkata` JVM timezone, and repository queries using the DML-only `routevya_app` account.

## Frontend Checks

```powershell
cd frontend
npm run typecheck
npm run build
```

Component and end-to-end tests will be expanded as UI pages and booking APIs are implemented in Phases 2–4.
