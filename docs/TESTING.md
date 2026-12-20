# Testing Guide

## Backend Tests

Run unit tests (and Spring tests) using the Maven Wrapper:

```powershell
cd backend
.\mvnw.cmd test
```

Phase 1 test coverage (5 tests passing):
- `BusBookingApplicationTests` — boots the full Spring Boot `4.2.1` context on Java 17 (`test` profile), executes Flyway `V1__init_baseline.sql`, initializes Hibernate/SpringDoc, and verifies `HealthService` reports `UP`.
- `HealthServiceTest` — verifies `UP` payload and safe `DEGRADED` handling when DB fails without leaking credentials.
- `HealthControllerTest` — verifies HTTP `200` on `UP` and HTTP `503` on `DEGRADED`.

## Frontend Checks

```powershell
cd frontend
npm run typecheck
npm run build
```

Component and end-to-end tests will be expanded as UI pages and booking APIs are implemented in Phases 2–4.
