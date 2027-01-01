# Security Notes

## Phase 1 Baseline Practices

- **No hardcoded credentials:** Database credentials are read from environment variables or a local Git-ignored `.env` file.
- **Safe health endpoint:** `/api/v1/health` returns only `UP`/`DOWN` status and database product name; SQL exceptions are logged with `SQLState` only and never returned to clients.
- **Centralized error handler:** `GlobalExceptionHandler` masks internal exceptions behind generic messages.
- **Explicit CORS:** Only configured origins (`CORS_ALLOWED_ORIGINS`) are permitted for `/api/**`.
- **Frontend secret boundary:** Only non-secret `VITE_*` variables are exposed to client code.

## Phase 3D–3F Security & Operational Hardening

- **Opaque booking tokens:** `POST /api/v1/bookings/drafts` generates 256-bit CSPRNG Base64URL tokens (`43` chars), stores only SHA-256 hex digests at rest, and delivers the plaintext token once via `X-Booking-Token` (`Cache-Control: no-store`).
- **Retrieval privacy & cache protection:** `GET /api/v1/bookings/current` verifies tokens in constant time (`MessageDigest.isEqual`), masks contact email/phone, omits internal DB IDs, returns identical generic `404 BOOKING_NOT_FOUND` for both malformed and unknown tokens, and sets `Cache-Control: no-store` on **every** response (`200`, `400`, `404`, `409`, `410`, `429`, `500`).
- **Production-safe logging (`application-prod.yml`):**
  - Disables Hibernate 7.4 JDBC error logging (`hibernate.jdbc.log.errors=false`) so nested constraint-violation messages cannot expose bound values, SHA-256 hashes, or contact details.
  - Excludes `db/seed` and forces `app.sample-seed.refresh-enabled=false`.
  - Sets `server.error.include-message/binding-errors/stacktrace=never` and `include-exception=false`.
  - In `prod`, `GlobalExceptionHandler` logs only an opaque correlation UUID (`errorRef`) and exception class names — never full exception objects, messages, stack traces, headers, request bodies, tokens, hashes, or raw PII. Non-`prod` profiles retain full diagnostic logging.
- **Per-client-IP rate limiting (`app.rate-limit.*`):**
  - Independent bounded in-memory fixed-window limits on `POST /api/v1/bookings/drafts` (default `5/min/IP`) and `GET /api/v1/bookings/current` (default `30/min/IP`).
  - Strictly ignores `X-Forwarded-For` unless `remoteAddr` matches an explicitly configured trusted proxy IP or CIDR (IPv4/IPv6). Walks trusted chains right-to-left with zero DNS lookups. IPv4-mapped IPv6 CIDRs (`::ffff:a.b.c.d/96..128` or hex equivalent) normalize cleanly to IPv4 `/0..32`; prefixes outside `96..128` (e.g., `::ffff:10.0.0.0/24`) are rejected at startup.
  - **Capacity/overflow policy:** Expired entries are reclaimed first when a bucket reaches `max-tracked-clients`. **Active rate-limit entries are never evicted** to admit new IPs (preventing high-cardinality IP churn from resetting existing limited clients). When full of active entries, previously untracked IPs fail safely in `O(1)` time with HTTP `429` (`Retry-After` derived from the earliest active window expiration).
  - **Controlled logging policy:** `BookingRateLimitInterceptor` emits at most one `WARN` summary per endpoint bucket per minute (`O(1)` memory, reporting `suppressedSinceLastLog`), preventing log amplification during floods while omitting client IPs, tokens, hashes, headers, and PII.
  - Returns HTTP `429 Too Many Requests` with `Retry-After` and safe generic JSON (preserving `Cache-Control: no-store` on retrieval).
  - **Limitation:** Limits are per JVM process (not distributed across multiple replicas). Multi-instance deployments should supplement or replace with gateway/Redis-backed limiting.
- **Deadlock-safe expiry sweep (`app.booking.expiry-sweep.*`):** Uses `FOR UPDATE SKIP LOCKED` on `bus_schedules` in ascending ID order so background expiry never blocks live draft writes, never touches `CONFIRMED`/`CANCELLED` bookings, and logs aggregate counts only.

## Phase 3H Simulated Payment & Webhook Security

- **Fail-closed production restrictions:** `PaymentSafetyGuard` fails startup whenever `SPRING_PROFILES_ACTIVE=prod` if `app.payment.sandbox-enabled=true` or `app.payment.provider=SIMULATED`, **regardless of `APP_DATA_MODE`**. `SimulatedSandboxPaymentProvider` is additionally gated by `@Profile("!prod")` and `@ConditionalOnProperty("app.payment.sandbox-enabled=true")`. `application-prod.yml` also disables `springdoc.api-docs.enabled` and `springdoc.swagger-ui.enabled`.
- **Webhook ingress & integrity:** `POST /api/v1/payments/webhooks/{provider}` enforces a configurable bounded raw-body read (`PAYMENT_MAX_WEBHOOK_BODY_BYTES`, default `65536`, HTTP `413` before HMAC/JSON parsing), a dedicated per-JVM rate-limit bucket (`PAYMENT_WEBHOOK`, default `60/min/IP`), raw-body HMAC-SHA256 verification (`MessageDigest.isEqual`), and timestamp replay checking (`±5m` default). Duplicate `(provider, provider_event_id)` receipts compare `payload_sha256` in constant time and quarantine mismatches atomically (`FAILED_NEEDS_REVIEW` on `RECEIVED`, never downgrading `PROCESSED`/`IGNORED`).
- **Lock-first confirmation & late-capture safety:** Stage B (`BookingConfirmationService`) acquires `bus_schedules` first and `payment_events` second (`findByIdForUpdate`), rejecting quarantined `FAILED_NEEDS_REVIEW` events without touching payment/booking/seat state. Only backend-verified `CAPTURED` events confirm eligible drafts; late/ineligible captures persist `captured_at_utc` and transition to `REFUND_PENDING`.
- **Idempotency & session safety:** `POST /api/v1/bookings/current/payments` requires `Idempotency-Key`, verifies `request_fingerprint` (`409` on mismatch), computes exact INR→paise server-side, never fabricates `REPLAY:` checkout sessions, suppresses session replay on ineligible `PENDING` payments (`NOT_APPLICABLE`), and applies `Cache-Control: no-store` on all payment endpoints (including `429`).
- **Per-JVM state note:** Both `InMemoryRateLimiter` and the initiation in-flight guard in `PaymentService` are single-instance/per-JVM; DB locks, unique constraints, and provider idempotency remain authoritative across instances.
- **Planned Phase 4 demo-payment trigger security *(planned — not implemented)*:** The owner-selected non-production demo outcome trigger endpoint must be opt-in only, disabled and fail-closed at startup whenever `SPRING_PROFILES_ACTIVE=prod`, authenticate via `X-Booking-Token`, verify payment-to-booking ownership and permitted transition, accept only a strict allowlist of outcomes (`CAPTURED`, `FAILED`, `PENDING`, optional `CANCELLED`), pull authoritative amount/currency from DB, generate unique replay-safe event IDs, apply bounded body reading and rate limiting, sign server-side with backend-only `PAYMENT_WEBHOOK_SECRET` (a development/demo self-signature, not external financial-provider verification), invoke `PaymentWebhookService.handleWebhook(...)` internally, and never expose the secret, accept browser-supplied HMACs, or allow direct `Payment.status`/`Booking.status` mutation. See [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md#20-implementation-milestones-updated-post-phase-3h).

## Production Considerations (Phase 6 & Future Live Gateway)

- Simulated payment & webhook security architecture is implemented per [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md) (real gateway integration, live merchant secrets, and real refund payouts remain deferred).
- Replace `useSSL=false` with verified TLS in production JDBC URLs.
- Use separated least-privilege database users (`routevya_app` DML-only, `routevya_migrator` DDL).
- Serve frontend and backend over HTTPS and configure `RATE_LIMIT_TRUSTED_PROXIES` strictly to the actual reverse proxy CIDR(s).
- Evaluate distributed rate limiting (e.g., Redis or API gateway) before horizontal scaling.
- Add audit logging and confirmation gates before consequential live booking/payment operations.
