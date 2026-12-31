# Testing Guide

## Backend Tests

Run unit tests (and Spring tests) using the Maven Wrapper:

```powershell
cd backend
.\mvnw.cmd test
```

Phase 3F security & operational hardening backend test suites:
- `ProductionLoggingConfigTest` — verifies `application-prod.yml` disables `hibernate.jdbc.log.errors`, excludes `db/seed`, disables `app.sample-seed.refresh-enabled`, suppresses Spring Boot error details, and confirms `GlobalExceptionHandler` logs only opaque `errorRef` + exception class names (zero tokens/hashes/PII/stack traces) in `prod` while retaining diagnostics outside `prod`.
- `ClientIpResolverTest` — verifies untrusted `X-Forwarded-For` spoofing rejection, right-to-left trusted-proxy peeling (IPv4/IPv6 CIDRs), IPv4-mapped IPv6 address & CIDR normalization (`::ffff:10.0.0.0/104` → `10.0.0.0/8`, hex form, rejection of `/24`, `/95`, `/129`), malformed header fallback, and hostname/invalid-CIDR rejection (zero DNS lookups).
- `InMemoryRateLimiterTest` — verifies per-endpoint/per-IP isolation, `Retry-After` calculation, window refill with mutable `Clock`, active-entry preservation under distinct-IP floods (fails safely with `429` for untracked overflow without resetting existing clients' limits, reclaims expired entries once windows end, strictly bounded memory), and **16-thread concurrent acquisition** enforcing the exact configured limit.
- `BookingRateLimitLogTest` — verifies bounded periodic `WARN` logging (`1/min` per bucket with `suppressedSinceLastLog`), zero log amplification across repeated `429` rejections, zero IP/token/header leakage, and preserved `Retry-After` / `Cache-Control: no-store`.
- `BookingRateLimitApiIntegrationTest` (H2 `test` profile with `app.rate-limit.enabled=true`) — verifies independent draft-creation & retrieval limits, `429 RATE_LIMIT_EXCEEDED` + `Retry-After`, `Cache-Control: no-store` preserved on retrieval `429`s, generic `404 BOOKING_NOT_FOUND` preserved on malformed/unknown tokens, untrusted spoofing rejected, and trusted-proxy IPv6 client isolation.
- `BookingExpirySweepIntegrationTest` (non-`@Transactional` H2 `test` profile + fixed UTC `Clock`) — verifies expired `DRAFT` (`expiresAtUtc <= nowUtc`) → `EXPIRED` and `HELD` → `EXPIRED`, future `DRAFT`/`CONFIRMED`/`CANCELLED`/`RELEASED` untouched, bounded `batch-size` ordering (oldest first), repeat idempotency, and seamless seat re-hold via `BookingDraftService`.

Phase 3E booking-draft retrieval backend test suites:
- `PiiMaskerTest` — verifies safe masking for email addresses (standard, 1-char local, trimmed, invalid, null) and phone numbers (international, formatted, short, empty, null).
- `BookingTokenServiceTest` — expanded with `isValidAccessTokenFormat` (43-char URL-safe Base64URL, wrong length, padding/invalid chars, blank/null) and constant-time `hashesEqual` checks.
- `BookingRetrievalApiIntegrationTest` (non-`@Transactional` H2 `test` profile + fixed UTC `Clock` at `2027-01-05T19:00:00Z`) — verifies `GET /api/v1/bookings/current` with valid token (`200 OK`, `Cache-Control: no-store`, no `X-Booking-Token` echoed, masked email/phone, zero internal DB IDs, zero token/hash/raw PII in body), cross-booking isolation (token A cannot retrieve booking B), missing/blank (`400 MISSING_BOOKING_TOKEN`), malformed **and** unknown tokens returning the identical generic `404 BOOKING_NOT_FOUND` (`"Booking not found."`, input not echoed), expired boundary `expiresAtUtc == nowUtc` & already `EXPIRED` (`410 BOOKING_DRAFT_EXPIRED`, zero PII, zero DB mutation), `CANCELLED` (`409 BOOKING_CANCELLED`), and `CONFIRMED` (`409 BOOKING_NOT_DRAFT`), asserting `Cache-Control: no-store` on **every** HTTP response.
- `BookingNoStoreErrorHeaderTest` — verifies `BookingNoStoreInterceptor` applies `Cache-Control: no-store` even on unexpected `500 Internal Server Error` responses from `GET /api/v1/bookings/current`.

Phase 3D booking-draft & seat-hold backend test suites:
- `BookingTokenServiceTest` — verifies 256-bit CSPRNG Base64URL token length (`43` chars), uniqueness, SHA-256 hex digest (`64` chars, deterministic, never equals plaintext), Crockford Base32 `displayCode` format, and blank/null rejection.
- `BookingDraftCollisionRetryTest` — Mockito unit tests verifying bounded 3-attempt retry exclusively on `uk_bookings_display_code` / `uk_bookings_access_token_hash`, returning only the winning attempt's token, `409 BOOKING_CONFLICT` after 3 consecutive collisions, and zero retries on `SEAT_ALREADY_UNAVAILABLE` or unrelated integrity errors (`uk_bseats_active_seat`).
- `BookingDraftCollisionApiIntegrationTest` (non-`@Transactional` H2 `test` profile w/ `@MockitoSpyBean` on `BookingTokenService`) — exercises real `REQUIRES_NEW` rollback against named H2 unique constraints (`uk_bookings_display_code`, `uk_bookings_access_token_hash`), verifying winning token return, `409 BOOKING_CONFLICT` after 3 consecutive collisions with no `X-Booking-Token` header, and zero surviving partial booking/passenger/seat rows.
- `BookingDraftApiIntegrationTest` (non-`@Transactional` H2 `test` profile + fixed UTC `Clock` at `2027-01-05T19:00:00Z`) — verifies `POST /api/v1/bookings/drafts` returns `201 Created` with `X-Booking-Token` header & `Cache-Control: no-store`, stores SHA-256 hash only, ignores forged client `totalAmountInr`, holds seats for exactly 15 minutes (`900s`), updates `GET /api/v1/schedules/{id}/seats` to `HELD`, reconciles expired `DRAFT`, `EXPIRED + CONFIRMED`, `CANCELLED + HELD`, and `CANCELLED + CONFIRMED` stale allocations while preserving genuinely `CONFIRMED` rows, and rejects duplicate/wrong-bus seats, unknown/cancelled/departed schedules, incomplete seat layouts, and invalid payloads with stable error codes.

Phase 3C & sample-data refresh backend test suites:
- `DevSampleScheduleRefresherTest` (H2 `test` profile + fixed UTC `Clock` at `2027-01-05T19:00:00Z` / `2027-01-06T00:30:00+05:30` IST) — verifies future IST service dates (`2027-01-07..09`), UTC timestamps (including overnight `PNQ→GOI`), idempotency (`15` created then `0`), skipping inactive routes, inactive origin/destination cities, and non-sample catalog records without overwriting existing rows while keeping other active corridors populated, `BusSearchService` discovery across all 4 corridors, non-`dev` bean exclusion, and `daysAhead` validation.
- `SeatAvailabilityApiIntegrationTest` (H2 `test` profile + fixed UTC `Clock` at `2027-01-05T19:00:00Z`) — verifies `GET /api/v1/schedules/{scheduleId}/seats` with no allocations, active `DRAFT + HELD`, `CONFIRMED + CONFIRMED` (with past expiry), expired `DRAFT + HELD` at boundary (`expiresAtUtc == nowUtc`), `RELEASED`/`EXPIRED` allocations, `CANCELLED`/`EXPIRED` bookings with stale `HELD` rows, exclusion of other-bus seats, reconciled counts, zero PII/booking field leakage, `404` unknown schedule, `400` for `0`/`-5`/`abc`, and `409 Conflict` (`SEAT_LAYOUT_NOT_CONFIGURED`) when `bus.totalSeats` differs from configured physical seats (`10` vs `0` and `10` vs `8`).

Phase 3B backend test suites:
- `AmenitiesParserTest` — verifies valid JSON array parsing/trimming and safe empty-list fallback for null, blank, malformed, or non-array payloads.
- `SampleProvenanceTest` — verifies composite `isSample` provenance (`true` if any contributing schedule/bus/operator/route is sample; `false` only when all are non-sample) for both `BusSearchResultDto` and `BusDetailsDto`.
- `BusDiscoveryApiIntegrationTest` (H2 `test` profile + fixed UTC `Clock` at `2026-12-27T19:00:00Z` / `2026-12-28T00:30:00+05:30` IST) — verifies all 4 Phase 3B endpoints (`GET /api/v1/cities`, `/routes`, `/buses/search`, `/buses/{id}`), prefix/wildcard escaping, directed route filtering & equal-name tie-breaker ordering, inactive origin/destination city `400`, inactive route schedule exclusion, IST/UTC date-boundary validation, exclusion of past/cancelled schedules, all 4 `BusType` filters, inclusive `maxFare`, allowlisted sorting & invalid sort rejection, pagination bounds, DTO fields (no `availableSeats`, no booking/passenger leaks), and `400`/`404` error payloads.
- `TimeConfigTest` — verifies injected `Clock` is always UTC and `TRAVEL_ZONE` is `Asia/Kolkata` even under a non-UTC JVM default timezone.
- `BusBookingApplicationTests` — boots Spring Boot `4.2.1` context on the H2 profile (`ddl-auto=create-drop`, `flyway.enabled=false` because `V2__create_booking_schema.sql` uses MySQL 8.4 `STORED` generated-column syntax).
- `HealthServiceTest` & `HealthControllerTest` — verify safe health payloads and HTTP `200`/`503` responses.
- `MySqlSchemaIntegrationTest` (enabled when `MYSQL_IT_ENABLED=true`, executed in GitHub Actions **`mysql-integration`** job against **real MySQL 8.4**, 11 tests total) — verifies V1→V2 migration upgrade, **explicit double execution** of `R__seed_dev_sample_data.sql`, Hibernate `ddl-auto=validate`, all 9 tables, unique constraints, composite FKs, generated flags, UTC/IST round-trip under `-Duser.timezone=Asia/Kolkata`, Phase 3B discovery/search repository queries, `DevSampleScheduleRefresher` rolling IST schedule creation/idempotency/inactive-city skipping (preserving original `is_active`), `SeatAvailabilityService` end-to-end evaluation, Phase 3D booking-draft persistence + stale-allocation reconciliation (`EXPIRED + HELD`, `CANCELLED + HELD`, and `CANCELLED + CONFIRMED` flipping MySQL `active_flag` to `NULL`) + confirmed-seat preservation (`active_flag = 1`), a **2-thread concurrent seat-hold race test** (`CountDownLatch`), Phase 3E read-only booking retrieval (`@EntityGraph` / `JOIN FETCH` after `entityManager.clear()`, masked PII, `410 BOOKING_DRAFT_EXPIRED` with zero DB mutation, `409 BOOKING_CANCELLED`, and `404 BOOKING_NOT_FOUND`), and Phase 3F scheduled expiry sweep (`FOR UPDATE SKIP LOCKED` skipping a locked schedule cleanly, expiring abandoned drafts, clearing MySQL `active_flag` to `NULL`, leaving active/confirmed rows at `active_flag = 1`, and repeat idempotency).

## Frontend Checks

```powershell
cd frontend
npm run typecheck
npm run build
```

Component and end-to-end tests will be expanded as UI pages and booking APIs are implemented in Phases 2–4.

## Phase 3H Simulated Payment & Confirmation Tests

- `PaymentSafetyGuardTest` — verifies simulated provider works in non-`prod`, fails startup under `prod` regardless of `APP_DATA_MODE` (`LIVE` or `SAMPLE`) or when `provider=SIMULATED`, fails when `webhook-secret` is blank, and confirms `SimulatedSandboxPaymentProvider` bean is not registered under `prod`.
- `PaymentCryptoAndMoneyTest` — verifies exact `BigDecimal` INR→paise conversion (rejecting negative and sub-paise inputs), `payment_ref` format/uniqueness, and HMAC-SHA256 raw-body & replay-window verification.
- `PaymentApiIntegrationTest` (H2 `test` profile + mutable UTC `Clock`) — verifies initiation (`201`, ignores client amount, `no-store`, simulated notice), idempotent replay (`200`), mismatched-fingerprint conflict (`409`), failed retry, pending state, invalid webhook signature (`401`), valid `CAPTURED` webhook confirmation, duplicate `PROCESSED` webhook no-op, stale out-of-order `FAILED` → `IGNORED`, late capture after expiry (`REFUND_PENDING` / `CAPTURED_AFTER_HOLD_EXPIRY`, zero seat theft, sweep protects `REFUND_PENDING`), ambiguous correlation → `FAILED_NEEDS_REVIEW`, interrupted `RECEIVED` event resume, and missing/unknown token `400`/`404` with `no-store`.
- `MySqlSchemaIntegrationTest.paymentSchemaConstraintsLateCaptureAndConcurrentConfirmationOnMySql84` — verifies `V1→V2→V3` migration, `payments` & `payment_events` existence, `uk_payments_booking_active`, `chk_payments_amount_consistency`, `uk_pevents_provider_event`, 2-thread concurrent confirmation serialization on `bus_schedules`, and late capture after expiry leaving Customer B's `active_flag = 1`.

*Note: Only simulated payment tests exist; no real payment gateway or real refund execution is implemented.*
