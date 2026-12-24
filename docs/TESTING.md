# Testing Guide

## Backend Tests

Run unit tests (and Spring tests) using the Maven Wrapper:

```powershell
cd backend
.\mvnw.cmd test
```

Phase 3B backend test suites:
- `AmenitiesParserTest` — verifies valid JSON array parsing/trimming and safe empty-list fallback for null, blank, malformed, or non-array payloads.
- `SampleProvenanceTest` — verifies composite `isSample` provenance (`true` if any contributing schedule/bus/operator/route is sample; `false` only when all are non-sample) for both `BusSearchResultDto` and `BusDetailsDto`.
- `BusDiscoveryApiIntegrationTest` (H2 `test` profile + fixed UTC `Clock` at `2026-12-27T19:00:00Z` / `2026-12-28T00:30:00+05:30` IST) — verifies all 4 Phase 3B endpoints (`GET /api/v1/cities`, `/routes`, `/buses/search`, `/buses/{id}`), prefix/wildcard escaping, directed route filtering & equal-name tie-breaker ordering, inactive origin/destination city `400`, inactive route schedule exclusion, IST/UTC date-boundary validation, exclusion of past/cancelled schedules, all 4 `BusType` filters, inclusive `maxFare`, allowlisted sorting & invalid sort rejection, pagination bounds, DTO fields (no `availableSeats`, no booking/passenger leaks), and `400`/`404` error payloads.
- `TimeConfigTest` — verifies injected `Clock` is always UTC and `TRAVEL_ZONE` is `Asia/Kolkata` even under a non-UTC JVM default timezone.
- `BusBookingApplicationTests` — boots Spring Boot `4.2.1` context on the H2 profile (`ddl-auto=create-drop`, `flyway.enabled=false` because `V2__create_booking_schema.sql` uses MySQL 8.4 `STORED` generated-column syntax).
- `HealthServiceTest` & `HealthControllerTest` — verify safe health payloads and HTTP `200`/`503` responses.
- `MySqlSchemaIntegrationTest` (enabled when `MYSQL_IT_ENABLED=true`, executed in GitHub Actions **`mysql-integration`** job against **real MySQL 8.4**) — verifies V1→V2 migration upgrade, **explicit double execution** of `R__seed_dev_sample_data.sql`, Hibernate `ddl-auto=validate`, all 9 tables, unique constraints, composite FKs, generated flags, UTC/IST round-trip under `-Duser.timezone=Asia/Kolkata`, AND the new Phase 3B discovery/search repository queries (`findActiveByNameOrCodePrefix` w/ escaping, `findActiveRoutes`, `findWithOperatorById`, paginated `JOIN FETCH` `searchScheduled` w/ `Sort` and `countQuery`).

## Frontend Checks

```powershell
cd frontend
npm run typecheck
npm run build
```

Component and end-to-end tests will be expanded as UI pages and booking APIs are implemented in Phases 2–4.
