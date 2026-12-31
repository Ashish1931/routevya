# Changelog

All notable changes to Routevya will be documented in this file.

## [0.9.0-alpha] - 2026-12-31 — Phase 3H Simulated Payment & Booking Confirmation

### Fixed (PR #10 Review)
- **Webhook quarantine vs confirmation race:** Stage B (`BookingConfirmationService`) now locks `payment_events` via `findByIdForUpdate` *after* the `bus_schedules` lock (strict acyclic order) and proceeds only for `RECEIVED` (`FAILED_NEEDS_REVIEW` returns `NEEDS_REVIEW` with zero payment/booking/seat/linkage changes). `PaymentEventReceiptService.markNeedsReview` uses an atomic conditional `UPDATE` (`WHERE id = :id AND processing_status = 'RECEIVED'`) so terminal `PROCESSED`/`IGNORED` states can never be downgraded.
- **Ineligible `PENDING` payment replay:** `PaymentService` checks `bookingEligible()` before returning checkout sessions on `PENDING` replays (both normal and concurrent), returning `checkoutSession: null` and `NOT_APPLICABLE` when expired, cancelled, departed, or no longer `HELD`.
- **Production SpringDoc restriction:** Disabled `springdoc.api-docs.enabled` and `springdoc.swagger-ui.enabled` in `application-prod.yml` while keeping dev/test API exploration enabled.
- **Pre-persistence concurrent initiation contract:** Explicitly documented and tested the narrow pre-persistence race (`409 PAYMENT_INITIATION_IN_PROGRESS`, retryable with same `Idempotency-Key`, no invented `paymentRef` or session) alongside post-persistence `202 IN_PROGRESS`.
- **Webhook duplicate payload integrity:** `PaymentEventReceiptService` now returns stored `payload_sha256`; `PaymentWebhookService` compares incoming raw payload digest in constant time, resumes `RECEIVED` events only on match, and quarantines conflicting duplicate payloads (`FAILED_NEEDS_REVIEW` on `RECEIVED`, never altering `PROCESSED`/`IGNORED` or mutating payments/bookings).
- **Idempotent retry & checkout-session recovery:** Removed fabricated `"REPLAY:" + providerOrderId` sessions; added `checkoutSessionStatus` (`READY`, `IN_PROGRESS`, `RECOVERY_REQUIRED`, `NOT_APPLICABLE`), `PaymentProviderAdapter.findPaymentOrderByRef`, `ProviderOrderRejectedException` vs ambiguous-timeout `INITIATED` retention (`markOrderCreationAmbiguous`), and single-JVM in-flight concurrency guard returning `202 IN_PROGRESS` without duplicate provider calls.
- **Schedule & seat-hold eligibility:** `PaymentInitiationTxService` now validates locked schedule status (`SCHEDULED` / `409 SCHEDULE_NOT_BOOKABLE`), future departure (`410 SCHEDULE_DEPARTED`), booking expiry, and active `HELD` seats (`409 SEAT_HOLD_INVALID`) before creating new payment attempts or remote orders.
- **Webhook security hardening:** Added dedicated configurable `PAYMENT_WEBHOOK` rate-limit bucket (single-instance/per-JVM, independent from initiation/status) and configurable bounded body read (`app.payment.max-webhook-body-bytes`, default `65536`, HTTP `413 WEBHOOK_PAYLOAD_TOO_LARGE` before HMAC verification or JSON parsing).

### Added
- **Additive migration `V3__create_payment_schema.sql`:** Added `payments` (`payment_ref` UNIQUE, provider-scoped `UNIQUE(provider, provider_order_id)` & `UNIQUE(provider, provider_payment_id)`, `UNIQUE(booking_id, idempotency_key)` + `request_fingerprint`, `CHECK (amount_paise = ROUND(amount_inr * 100))`, stored generated `active_attempt_flag`) and `payment_events` (`UNIQUE(provider, provider_event_id)`, nullable normalized correlation fields + lookup indexes, nullable `payment_id` FK, `payload_sha256` only, `CHECK` on `processing_status`). `V1` and `V2` preserved unchanged.
- **Provider-neutral adapter & non-prod simulated provider:** `PaymentProviderAdapter`, `SimulatedSandboxPaymentProvider` (`@Profile("!prod")`, `@ConditionalOnProperty("app.payment.sandbox-enabled=true")`, raw-body HMAC-SHA256 + timestamp replay verification, zero real money/gateways), `PaymentProperties`, and `PaymentSafetyGuard` (fails startup whenever `prod` profile is active with sandbox enabled or `provider=SIMULATED`, regardless of `APP_DATA_MODE`).
- **Three-transaction confirmation & payment services:** `PaymentInitiationTxService` (lock-first `REQUIRES_NEW`, `Idempotency-Key` + `request_fingerprint`, exact `BigDecimal` INR→paise), `PaymentService` (provider calls outside DB locks), `PaymentEventReceiptService` (`REQUIRES_NEW`, `RECEIVED`, `payment_id=NULL`, no payment/booking reads), `PaymentScheduleLookupService` (closed read-only Stage A resolving immutable `schedule_id` unambiguously), `BookingConfirmationService` (Stage B `REQUIRES_NEW`, `bus_schedules` lock first, correlation/amount revalidation, `CONFIRMED` or late-capture `REFUND_PENDING` with `CAPTURED_AFTER_HOLD_EXPIRY` / `CAPTURED_BOOKING_INELIGIBLE`), and `PaymentWebhookService` (bounded invalid-webhook logging).
- **REST APIs & security wiring:** `PaymentController` (`POST/GET /api/v1/bookings/current/payments`, `Cache-Control: no-store`, rate limited), `PaymentWebhookController` (`POST /api/v1/payments/webhooks/{provider}`, HMAC-verified raw bytes), `UnauthorizedException` (`401`), `MISSING_IDEMPOTENCY_KEY` (`400`), and `Idempotency-Key` CORS header.
- **Expiry integration:** Extended `BookingExpirySweepBatchService` and `BookingDraftAttemptService` to cancel `INITIATED`/`PENDING` payment attempts (`HOLD_EXPIRED`) atomically when drafts expire, without touching `CAPTURED`/`REFUND_PENDING`/`REFUNDED`.
- **Tests:** `PaymentSafetyGuardTest`, `PaymentCryptoAndMoneyTest`, `PaymentApiIntegrationTest`, and `paymentSchemaConstraintsLateCaptureAndConcurrentConfirmationOnMySql84` in `MySqlSchemaIntegrationTest` (upgraded `V1→V2→V3`).

### Note
- **SIMULATED PAYMENT ONLY — NO REAL MONEY IS TRANSFERRED.** No real payment gateway, live refund execution, or frontend checkout UI is included (frontend booking/checkout remains Phase 4).

## [0.8.2-alpha] - 2026-12-24 — Product & Business Decisions (Docs Only)

### Added (Documentation Only — No Code or Migrations Changed)
- Added [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md) recording the eight owner-selected planning defaults (mandatory online production payment model, no real provider selected yet, strict 15-minute hold, full refund on late capture, operator-aware cancellation direction, transparent demo/production pricing, simulated-payment-only hackathon boundary, and guest-first booking with optional future accounts), clearly separating production policy, hackathon scope, provisional legal/commercial/tax items, and unimplemented features.
- Cross-linked `PRODUCT_BUSINESS_DECISIONS.md` from Section 5 of `PHASE_3G_PAYMENT_CONFIRMATION_ADR.md`.

## [0.8.1-alpha] - 2026-12-24 — Phase 3G Payment & Confirmation Architecture (Docs Only)

### Added (Documentation Only — No Code or Migrations Changed)
- Added [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md) defining the architecture baseline, payment model comparison, unresolved owner decisions, separate `BookingStatus` and payment state machines, provider-neutral adapter design, webhook verification, idempotency, payment-vs-expiry race resolution, proposed API contracts (not implemented), cancellation/refund boundaries, Open Agentic Web alignment, proposed `V3` schema, testing strategy, and threat model.

### Changed (Documentation Consistency & PR #8 Review Corrections)
- Corrected confirmation lock ordering in `PHASE_3G_PAYMENT_CONFIRMATION_ADR.md` to a two-stage lookup (separate closed read-only `schedule_id` transaction before `REQUIRES_NEW` lock-first `BookingConfirmationService`).
- Defined Phase 3H expiry-sweep extension (`INITIATED`/`PENDING` → `CANCELLED` atomically with `DRAFT` → `EXPIRED` and `HELD` → `EXPIRED`; never overwriting `CAPTURED`/`REFUND_PENDING`/`REFUNDED`).
- Replaced inaccurate `HOLD_EXPIRED_BEFORE_CAPTURE` with `CAPTURED_AFTER_HOLD_EXPIRY` / `CAPTURED_BOOKING_INELIGIBLE` for captured-payment refund obligations.
- Standardized stable merchant reference on `payment_ref` (removing undefined `merchant_order_ref`), switched to provider-scoped unique constraints (`UNIQUE(provider, provider_order_id)`, `UNIQUE(provider, provider_payment_id)`), added `amount_paise = ROUND(amount_inr * 100)` CHECK invariant, and added `request_fingerprint` conflict handling (`409 IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST`).
- Updated `PHASE_3_DESIGN.md` opening status to reflect merged Phases 3E (`d03e879`, PR #6) and 3F (`56229d6`, PR #7) and Phase 3G proposed PR #8 status.
- Synced stale descriptions across `PHASE_3_DESIGN.md` (`BOOKED` seat-map status), `DATABASE_DESIGN.md` (`access_token_hash` implemented in 3D/3E), and `API_DOCUMENTATION.md` (expiry sweep moved out of deferred list), and cross-linked the Phase 3G ADR in `SECURITY.md` and `TESTING.md`.

## [0.8.0-alpha] - 2026-12-24 — Phase 3F Security & Operational Hardening

### Fixed (PR #7 Review)
- **Rate-limit log amplification (`BookingRateLimitInterceptor`):** Replaced per-request `WARN` logging on HTTP `429` with a bounded `O(1)` periodic summary per bucket (max 1 `WARN`/min/bucket with `suppressedSinceLastLog`), preserving `Retry-After`, `Cache-Control: no-store`, and zero IP/token/hash/PII logging.
- **Active rate-limit state preservation (`InMemoryRateLimiter`):** Stopped evicting active client entries when `max-tracked-clients` is full. Expired entries are reclaimed first; if all slots remain active, untracked IPs fail safely with `429` (`O(1)` fast path via tracked `earliestWindowEnd`), preserving existing clients' limits and strict heap bounds.
- **IPv4-mapped IPv6 CIDR normalization (`ClientIpResolver`):** Properly maps prefixes `96..128` (e.g., `::ffff:10.0.0.0/104` → `10.0.0.0/8`, including hex form) and explicitly rejects invalid mapped prefixes `< 96` or `> 128` instead of misinterpreting them as IPv4 prefixes.
- **Tests:** Added `BookingRateLimitLogTest`, expanded `InMemoryRateLimiterTest` (overflow preservation + 16-thread concurrency), and expanded `ClientIpResolverTest` (mapped IPv6 CIDR normalization & invalid prefix rejection).

### Added
- **Production profile (`application-prod.yml`):** Disables Hibernate 7.4 JDBC error logging (`hibernate.jdbc.log.errors=false`), excludes `db/seed`, disables `app.sample-seed.refresh-enabled`, and suppresses Spring Boot default error message/binding/stacktrace/exception fields.
- **Production-safe exception logging (`GlobalExceptionHandler`):** Generates opaque correlation UUIDs (`errorRef`) on unexpected `500` responses; in `prod`, logs only `errorRef` and exception/root-cause class names (zero messages, stack traces, tokens, hashes, or PII) while retaining diagnostics in non-`prod` profiles.
- **Configurable per-IP in-memory rate limiting:** Added `RateLimitProperties`, `ClientIpResolver` (IPv4/IPv6 CIDR, zero DNS lookups, strict trusted-proxy peeling, untrusted `X-Forwarded-For` spoofing ignored), `InMemoryRateLimiter` (bounded map with expired-then-oldest eviction, injected UTC `Clock`), and `BookingRateLimitInterceptor` registered after `BookingNoStoreInterceptor` (`POST /api/v1/bookings/drafts` `5/min/IP`, `GET /api/v1/bookings/current` `30/min/IP`, independent buckets, `429 RATE_LIMIT_EXCEEDED` + `Retry-After`, `Cache-Control: no-store` preserved on retrieval `429`s). Exposed `Retry-After` in `CorsConfig`.
- **Scheduled expiry sweep for abandoned drafts:** Added `BookingExpiryProperties`, `SchedulingConfig`, `ExpiredDraftRef` projection, `BusScheduleRepository.findByIdForUpdateSkipLocked` (`FOR UPDATE SKIP LOCKED`, Hibernate `Timeouts.SKIP_LOCKED_MILLI = -2`), `BookingExpirySweepBatchService` (`REQUIRES_NEW` per schedule), `BookingExpirySweepService` (ascending `schedule_id` order, bounded batch size, UTC `Clock`, aggregate-only logging), and `BookingExpirySweepScheduler` (`fixedDelay`). Transitions expired `DRAFT` (`expiresAtUtc <= nowUtc`) and `HELD` allocations to `EXPIRED` without touching `CONFIRMED`, `CANCELLED`, or `RELEASED` rows.
- **Tests:** `ProductionLoggingConfigTest`, `ClientIpResolverTest`, `InMemoryRateLimiterTest`, `BookingRateLimitApiIntegrationTest`, `BookingExpirySweepIntegrationTest`, and `expirySweepExpiresDraftsClearsActiveFlagAndSkipsLockedScheduleOnMySql84` in `MySqlSchemaIntegrationTest`.

### Changed
- Zero database migrations (`V1`, `V2`, and `R__seed_dev_sample_data.sql` unchanged).
- Disabled `app.rate-limit.enabled` and `app.booking.expiry-sweep.enabled` in `application-test.yml` so shared fixed-clock functional test suites stay deterministic; dedicated tests enable and verify both features.
- Updated `README.md`, `docs/SECURITY.md`, `docs/ENVIRONMENT_VARIABLES.md`, `docs/API_DOCUMENTATION.md`, `docs/PHASE_3_DESIGN.md`, and `docs/TESTING.md`.

## [0.7.0-alpha] - 2026-12-24 — Phase 3E Booking Draft Retrieval

### Fixed (PR #6 Review)
- Aligned malformed token handling on `GET /api/v1/bookings/current` with the Phase 3 security decision: malformed and unknown tokens now both return identical generic `404 Not Found` (`BOOKING_NOT_FOUND`, `"Booking not found."`, input not echoed). Missing/blank headers continue returning `400 MISSING_BOOKING_TOKEN`.
- Added `BookingNoStoreInterceptor` registered on `/api/v1/bookings/current` so **every** HTTP outcome (`200`, `400`, `404`, `409`, `410`, and `500`) carries `Cache-Control: no-store`.
- Updated `docs/PHASE_3_DESIGN.md` status codes table (`200`, `400`, `404`, `409`, `410`), removed outdated deferred masked-PII note, and added `BookingNoStoreErrorHeaderTest` plus header assertions on every error status in `BookingRetrievalApiIntegrationTest`.

### Added
- Read-only `GET /api/v1/bookings/current` (`BookingController`, `BookingRetrievalService`) accepting the opaque 256-bit CSPRNG token solely via the `X-Booking-Token` request header (`Cache-Control: no-store`, never echoed in response or logs).
- Token validation & constant-time hash verification (`BookingTokenService.isValidAccessTokenFormat`, `hashesEqual` via `MessageDigest.isEqual`).
- Eager read queries (`BookingRepository.findDetailedByAccessTokenHash` with `@EntityGraph`, `BookingSeatRepository.findDetailedByBookingId` with `JOIN FETCH`) — 2 constant queries, zero N+1, zero `LazyInitializationException`.
- Sanitized DTOs (`BookingDraftDetailsResponse`, `BookingDraftDetailsSeatDto`) and `PiiMasker` (masked email/phone, zero internal DB IDs, zero token/hash exposure).
- `GoneException` (`410 Gone`, `BOOKING_DRAFT_EXPIRED`), optional `code` on `ResourceNotFoundException`, and `MissingRequestHeaderException` handling (`400 MISSING_BOOKING_TOKEN`) in `GlobalExceptionHandler`.
- `PiiMaskerTest`, expanded `BookingTokenServiceTest`, `BookingRetrievalApiIntegrationTest` (H2 + fixed UTC `Clock`), and real MySQL 8.4 retrieval test in `MySqlSchemaIntegrationTest`.

### Changed
- Zero database migrations (`V1`, `V2`, and `R__seed_dev_sample_data.sql` unchanged) and zero Phase 3D write-path changes.
- Updated `README.md`, `docs/API_DOCUMENTATION.md`, `docs/PHASE_3_DESIGN.md`, and `docs/TESTING.md`.

## [0.6.0-alpha] - 2026-12-24 — Phase 3D Booking Draft Creation & 15-Minute Seat Holds

### Fixed (PR #5 Review)
- Extended stale-allocation reconciliation (`BookingSeatRepository.findStaleActiveAllocationsForSchedule`) to clean up both `HELD` and `CONFIRMED` active allocations belonging to `EXPIRED` (→ `EXPIRED`) or `CANCELLED` (→ `RELEASED`) bookings, matching Phase 3C seat-map availability while leaving genuinely `CONFIRMED` bookings untouched.
- Split draft execution into `BookingDraftAttemptService` (`@Transactional(propagation = Propagation.REQUIRES_NEW)`) and non-transactional retry coordinator `BookingDraftService` (up to 3 attempts exclusively for `uk_bookings_display_code` and `uk_bookings_access_token_hash` collisions, rolling back failed attempts completely with zero partial rows and returning only the winning token).
- Added explicit `@UniqueConstraint` names (`uk_bookings_display_code`, `uk_bookings_access_token_hash`) on `Booking` entity matching `V2__create_booking_schema.sql` (zero schema migrations).
- Added `BookingDraftCollisionRetryTest`, `BookingDraftCollisionApiIntegrationTest` (real H2 `REQUIRES_NEW` rollback tests), and `CANCELLED + CONFIRMED` assertions in both H2 and real MySQL 8.4 tests.

### Added
- `POST /api/v1/bookings/drafts` (`BookingController`, `BookingDraftService`) creating `DRAFT` bookings with 15-minute `HELD` seat holds (`app.booking.draft-hold-duration`, default `PT15M`), server-side fare computation, and zero payment/confirmation side effects.
- `BookingTokenService`: 256-bit CSPRNG Base64URL access tokens (`43` chars), SHA-256 hex digest storage (`access_token_hash`), and Crockford Base32 `display_code` support labels (`RV-D-XXXXXX`). Plaintext token returned **once** via `X-Booking-Token` header (`Cache-Control: no-store`); never stored, logged, or placed in URLs/bodies.
- Exclusive schedule row lock (`BusScheduleRepository.findByIdForUpdate` using `PESSIMISTIC_WRITE`, first read in transaction) preventing MySQL repeatable-read stale snapshots and concurrent double-holds.
- Initial in-transaction stale-allocation reconciliation (`BookingRepository.findBySchedule_IdAndStatusAndExpiresAtUtcLessThanEqual` and `BookingSeatRepository.findStaleHeldAllocationsForSchedule`, later widened to `findStaleActiveAllocationsForSchedule` in the PR #5 review fix above) transitioned expired `DRAFT` bookings and stale allocations before inserting replacement holds while leaving genuinely `CONFIRMED` bookings untouched.
- Validated request/response DTOs (`CreateBookingDraftRequest`, `PassengerSeatRequest`, `BookingDraftResponse`, `BookingDraftSeatDto`), optional `code` on `BadRequestException`, and `GlobalExceptionHandler` `409 Conflict` (`BOOKING_CONFLICT`) mappings for lock and data-integrity collisions.
- `BookingTokenServiceTest`, `BookingDraftApiIntegrationTest` (H2 + fixed UTC `Clock`), and two real MySQL 8.4 tests in `MySqlSchemaIntegrationTest` (stale reconciliation + 2-thread concurrent seat-hold race).

### Changed
- Exposed `X-Booking-Token` in `CorsConfig`; added `app.booking.draft-hold-duration` default in `application.yml`.
- Zero new database migrations (`V1`, `V2`, and `R__seed_dev_sample_data.sql` unchanged).
- Updated `README.md`, `docs/API_DOCUMENTATION.md`, `docs/PHASE_3_DESIGN.md`, and `docs/TESTING.md`.

## [0.5.0-alpha] - 2026-12-24 — Phase 3C Seat Map & Availability API

### Added
- Read-only `GET /api/v1/schedules/{scheduleId}/seats` (`ScheduleController`, `SeatAvailabilityService`) returning ordered physical seat layout, point-in-time status (`AVAILABLE`, `HELD`, `BOOKED`), reconciled seat counts, `snapshotAtUtc`, `timezone: "Asia/Kolkata"`, and composite `isSample` provenance.
- Typed response DTOs (`SeatAvailabilityStatus`, `SeatMapItemDto`, `SeatMapResponse`) and minimal `SeatAllocationView` JPQL projection (excludes passenger, contact, token, and display-code columns).
- `BusScheduleRepository.findDetailedById` (`JOIN FETCH` route, bus, operator) and `BookingSeatRepository.findActiveAllocationViews` (filters by `allocationStatus IN (HELD, CONFIRMED)` and `bus.id` for identical MySQL 8.4 and H2 behavior).
- `SeatAvailabilityApiIntegrationTest` (H2 + fixed UTC `Clock`) and order-independent MySQL 8.4 integration test `seatMapAvailabilityExecutesCorrectlyAndOrderIndependentlyOnMySql84` in `MySqlSchemaIntegrationTest`.

### Fixed (PR #4 Review)
- `DevSampleScheduleRefresher` now verifies both `originCity.isActive()` and `destinationCity.isActive()` (eagerly loaded via `@EntityGraph` on `BusRouteRepository.findByOriginCity_CodeAndDestinationCity_Code`) before creating sample schedules, and documents startup-only execution.
- `SeatAvailabilityService` now enforces `bus.getTotalSeats() == physicalSeats.size()`, returning HTTP `409 Conflict` (`code: "SEAT_LAYOUT_NOT_CONFIGURED"`) via new `ConflictException` instead of silently returning an incomplete/empty seat map.
- Documented Phase 3D stale-allocation reconciliation requirement in `docs/PHASE_3_DESIGN.md` and expanded the `GET /api/v1/schedules/12/seats` response example in `docs/API_DOCUMENTATION.md` to show all 8 seats.

### Changed
- No database migrations added; `V1__init_baseline.sql` and `V2__create_booking_schema.sql` remain untouched.
- Updated `README.md`, `docs/API_DOCUMENTATION.md`, `docs/PHASE_3_DESIGN.md`, and `docs/TESTING.md`.

## [0.4.1-alpha] - 2026-12-24 — Development Sample Data Refresh

### Added
- `DevSampleScheduleRefresher` (`@Profile("dev")` + `@ConditionalOnProperty("app.sample-seed.refresh-enabled=true")`): idempotently ensures future `is_sample = TRUE` schedules exist across `PNQ→BOM`, `BOM→PNQ`, `PNQ→GOI`, and `PNQ→BLR` for the next `app.sample-seed.days-ahead` (default `3`) `Asia/Kolkata` calendar days using the injected UTC `Clock`.
- `BusScheduleRepository.existsByBus_IdAndDepartureAtUtc` for non-destructive idempotency checks backed by `uk_schedules_bus_departure`.
- `DevSampleScheduleRefresherTest` (IST/UTC midnight boundary, idempotency, non-sample/inactive guard, `BusSearchService` discovery, non-`dev` exclusion) and MySQL 8.4 test in `MySqlSchemaIntegrationTest`.

### Changed
- Kept `db/seed/R__seed_dev_sample_data.sql` unchanged as the static sample catalog seed (Flyway repeatable migrations only re-run on checksum changes, not daily).
- Added default `app.sample-seed.refresh-enabled: false` in `application.yml` and enabled it strictly in `application-dev.yml`.
- Updated `docs/DATABASE_DESIGN.md` and `docs/DEVELOPMENT_SETUP.md`.

## [0.4.0-alpha] - 2026-12-24 — Phase 3B Bus Search & Discovery APIs

### Added
- Four read-only discovery/search REST endpoints (`CityController`, `RouteController`, `BusController`):
  - `GET /api/v1/cities?q=` (active cities, trimmed case-insensitive prefix match with escaped `LIKE` wildcards, ordered by `name, code`).
  - `GET /api/v1/routes?origin=&destination=` (directed active routes with active cities, `EntityGraph` fetch, `400` on unknown/inactive supplied city codes).
  - `GET /api/v1/buses/search` (required `origin`, `destination`, IST `date`; optional `busType`, inclusive `maxFare`, allowlisted `sort`, validated `page`/`size` `1..50`; excludes past departures via injected UTC `Clock` and cancelled schedules; `JOIN FETCH` + explicit `countQuery`; dedicated `BusSearchResponse` DTO).
  - `GET /api/v1/buses/{id}` (`BusDetailsDto` with operator & parsed amenities, `404` when absent, no booking/passenger data).
- Typed Java record DTOs (`CityDto`, `RouteDto`, `BusSearchResultDto`, `BusSearchResponse`, `BusDetailsDto`), `AmenitiesParser` (Jackson 3 safe parsing), `BadRequestException`, and `ResourceNotFoundException`.
- Comprehensive tests: `AmenitiesParserTest`, `BusDiscoveryApiIntegrationTest` (fixed IST/UTC midnight-straddling `Clock`), and extended real MySQL 8.4 query checks in `MySqlSchemaIntegrationTest`.

### Changed
- Extended existing `CityRepository`, `BusRouteRepository`, `BusScheduleRepository`, and `BusRepository` (no duplicates, no schema/migration changes; `V1` and `V2` untouched).
- Extended `GlobalExceptionHandler` for `400`/`404`/missing/type-mismatch/constraint errors while preserving safe generic `500` responses.
- Updated `docs/API_DOCUMENTATION.md`, `docs/TESTING.md`, `docs/PHASE_3_DESIGN.md`, and `README.md`.

## [0.3.0-alpha] - 2026-12-23 — Phase 3A Database Foundation

### Fixed (PR #2 Review)
- Added `bookings` `UNIQUE(id, schedule_id)` and `booking_seats` composite FK `fk_bseats_booking_schedule (booking_id, schedule_id)` preventing mismatched schedule allocations on the same bus.
- Replaced unconditional `UNIQUE(passenger_id)` with stored generated `active_passenger_flag` and `UNIQUE(passenger_id, active_passenger_flag)` so passengers cannot hold multiple active seats while preserving released/expired allocation history and supporting reassignment.
- Added explicit double-execution MySQL 8.4 test of `R__seed_dev_sample_data.sql` via `ResourceDatabasePopulator` (bypassing Flyway checksum caching) and constraint-name assertions for all composite FKs/unique keys.

### Added
- Flyway migration `V2__create_booking_schema.sql` (MySQL 8.4 / InnoDB / `utf8mb4`): 9 tables with `DECIMAL(10,2)` INR amounts, `DATETIME(3)` UTC columns, `CHECK` constraints, `UNIQUE(bus_id, departure_at_utc)`, composite FKs (same-booking passenger, same-bus schedule/seat), `UNIQUE(passenger_id)`, stored generated `active_flag`, and `UNIQUE(schedule_id, seat_id, active_flag)`. `V1__init_baseline.sql` preserved unchanged.
- Development-only repeatable seed script `db/seed/R__seed_dev_sample_data.sql` + `application-dev.yml` (fictitious operators only, `is_sample = TRUE`, MySQL 8.4 row-alias syntax, zero deprecated `VALUES()`).
- 7 enums, 9 unidirectional JPA entities (`BigDecimal`, `LocalDate`, `Instant`, `insertable=false, updatable=false` for `active_flag`), and 9 focused Spring Data JPA repositories.
- `TimeConfig` providing authoritative UTC `Clock` bean and `TRAVEL_ZONE = Asia/Kolkata`.
- `TimeConfigTest` and real MySQL 8.4 `MySqlSchemaIntegrationTest` (V1→V2 upgrade, Hibernate `ddl-auto=validate`, constraint enforcement, active_flag re-hold, non-UTC JVM UTC round-trip).
- GitHub Actions `mysql-integration` CI job running `mysql:8.4` with separated DML `routevya_app` and DDL `routevya_migrator` accounts.

### Changed
- Standardized JDBC/Hibernate timezone configuration to UTC (`connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`, `hibernate.jdbc.time_zone=UTC`).
- Updated H2 `application-test.yml` to `flyway.enabled=false` + `ddl-auto=create-drop` (unit/context only; real Flyway V1→V2 runs on MySQL 8.4).

## [0.2.2] - 2026-12-23 — Phase 3 Design Refinement & Verified Status Sync

### Changed (Documentation Only — No Application Code Changed)
- Refined [PHASE_3_DESIGN.md](PHASE_3_DESIGN.md): separated short `display_code` from 256-bit CSPRNG `access_token` (SHA-256 `access_token_hash` stored at rest, header-based lookup, masked PII, no sequential IDs), added composite FKs/unique keys enforcing same-booking passenger ownership, one seat per passenger, and schedule-bus-seat alignment, standardized UTC `DATETIME(3)` storage and `UTC_TIMESTAMP(3)` expiry comparisons, and detailed concurrent double-booking prevention.
- Synced `README.md`, `DATABASE_DESIGN.md`, `DEVELOPMENT_SETUP.md`, and `REQUIRED_USER_INPUTS.md` with verified local MySQL 8.4 (`routevya_app`, `routevya_migrator`, Flyway `V1`, `/api/v1/health` `UP`/`MySQL`) and passing GitHub Actions CI checks.

## [0.2.1] - 2026-12-23 — Phase 2 Security Hardening, CI & Phase 3 Design

### Security & Database
- Removed deprecated `$env:MYSQL_PWD` from `scripts/setup-local-mysql.ps1`; replaced with ACL-protected temporary MySQL `--defaults-extra-file` option files zero-overwritten and deleted in `finally`.
- Made `scripts/setup-local-mysql.ps1` idempotent: never rotates existing passwords silently (requires explicit `-RotatePasswords` + `YES` confirmation).
- Separated runtime DML account `routevya_app`@`127.0.0.1` (`SELECT, INSERT, UPDATE, DELETE`) from Flyway migration account `routevya_migrator`@`127.0.0.1` (`SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES`; no `DROP`/`TRIGGER`).
- Configured separate `spring.flyway.user`/`password` in `application.yml` (`DB_MIGRATION_USERNAME`, `DB_MIGRATION_PASSWORD`) and aligned JDBC host to `127.0.0.1`.

### CI & Documentation
- Added GitHub Actions CI workflow (`.github/workflows/ci.yml`) running frontend `npm ci`, `typecheck`, `build` and backend `./mvnw test` (Java 17, H2 test profile).
- Added [PHASE_3_DESIGN.md](PHASE_3_DESIGN.md) (ER diagram, REST APIs, seat-safety locking & unique constraint design, sample-data separation, testing strategy).
- Updated setup, database, environment, README, and required-inputs docs.

## [0.2.0] - 2026-12-22 — Phase 2 Design System & Homepage

### Added
- Routevya design tokens (`frontend/src/styles/tokens.css`), custom inline SVG `BrandLogo`, and reusable UI primitives (`Button`, `Container`, `SectionHeading`, `StatusBadge`).
- Responsive homepage (`/`): sticky `Navbar` with mobile drawer (`< lg`), `HeroSection`, `BusSearchForm` (city swap, validation, honest Phase 2 preview banner), `PopularRoutesSection` (4 sample corridors), `WhyRoutevyaSection`, `HowItWorksSection`, `AgenticWebSection`, and `Footer`.
- Preserved Phase 1 live health diagnostic at `/status` and branded 404 page.
- Locally bundled editorial travel imagery (`frontend/src/assets/`).
- Secure local MySQL setup script (`scripts/setup-local-mysql.ps1`) creating dedicated least-privilege user `routevya_app` and updating Git-ignored `.env`.

### Changed
- Upgraded frontend tooling: `vite` `6.4.6` → `8.4.5`, `@vitejs/plugin-react` `4.7.0` → `6.3.1`, `typescript` `5.9.3` → `7.1.2`; added `lucide-react` `1.94.0`.
- Synchronized `frontend/package-lock.json` root name to `routevya-web`.
- Updated default runtime MySQL username in `.env.example` and `application.yml` from `root` to `routevya_app`.
- Fixed 3 visual QA issues spotted during browser inspection (stale search error on route card click, tablet `768px` nav wrapping, corridor badge contrast).

## [0.1.1] - 2026-12-22 — Routevya Branding & GitHub Setup

### Changed
- Adopted **Routevya** (*Every intercity route, made effortless.*) across frontend, backend configuration, `.env.example`, README, and documentation.
- Updated `DEVELOPMENT_SETUP.md` and `REQUIRED_USER_INPUTS.md` after verifying bare `npm` (`11.16.0`) in a fresh PowerShell session and `gh auth status` (`Ashish1931`).
- Added `ADR-002-brand-selection-routevya.md`.
- Published public GitHub repository `https://github.com/Ashish1931/routevya` (`main` and `development` branches).

## [0.1.0] - 2026-12-20 — Phase 1 Foundation

### Added
- Monorepo structure (`backend/`, `frontend/`, `docs/`, `infrastructure/`, `scripts/`, `.github/`).
- Java 17 + Spring Boot `4.2.1` backend with Maven Wrapper, Flyway (`V1__init_baseline.sql`), MySQL 8.4 config, CORS, typed properties, global error handler, OpenAPI/Swagger, and `GET /api/v1/health`.
- React 19 + TypeScript + Vite + Tailwind CSS v4 + React Router frontend displaying live backend and database health.
- Unit tests (`HealthServiceTest`, `HealthControllerTest`).
- `.gitignore`, `.env.example`, `docker-compose.yml`, `LICENSE`, `CONTRIBUTING.md`, `README.md`.
- Initial documentation set and ADR-001.
- Brand-alternative research (`docs/BRANDING_CANDIDATES.md`) retiring the earlier working name.
