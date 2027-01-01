# Phase 3G — Payment & Booking Confirmation Architecture Decision Record (ADR)

> **Status:** `ACCEPTED — CORE SIMULATED PAYMENT FLOW IMPLEMENTED IN PHASE 3H (PR #10, 9e756cd)`
> **Original ADR Date:** 2026-12-24 *(historical architecture record merged in PR #8 at `263cbaa`; status reconciled post-Phase-3H)*
> **Implementation & docs:** [API_DOCUMENTATION.md](API_DOCUMENTATION.md) · [DATABASE_DESIGN.md](DATABASE_DESIGN.md) · [TESTING.md](TESTING.md) · [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md)
> **Scope Note:** Historical sections below preserve the original Phase 3G architectural rationale. Simulated payment and booking confirmation are now **implemented in Phase 3H**; real payment gateways, real refund execution, cancellation workflows, customer accounts, frontend checkout UI, and Open Agentic Web integration remain **deferred**.

---

## 1. Purpose and Scope

This ADR defines the technical and business architecture for moving a Routevya booking from a temporary **15-minute `DRAFT` hold** to an authoritative **`CONFIRMED` booking** backed by verified payment state.

It explicitly answers:
1. What a successful booking means vs. a draft, a payment authorization, or a captured payment.
2. When a `HELD` seat becomes `CONFIRMED` — and why payment success never automatically overrides seat validity.
3. Which business payment model planning default applies (recorded in [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md)) and which commercial, legal, tax, and provider details remain open for future production.
4. How payment-provider events are authenticated, deduplicated, and processed out of order.
5. How payment-versus-expiry races are resolved safely without double-booking or silent confirmation.
6. How future Open Agentic Web (WWAW) interactions stay authorized, auditable, and secret-free.

### Status Boundary (Implemented vs. Deferred — Reconciled Post-Phase-3H)

| Category | Status | Scope |
| --- | --- | --- |
| Phase 3A Database Foundation (`V2`) | **Implemented** | 9 MySQL 8.4 tables, composite FKs, generated `active_flag` / `active_passenger_flag`, UTC `Clock` |
| Phase 3B Discovery & Search APIs | **Implemented** | `GET /api/v1/cities`, `/routes`, `/buses/search`, `/buses/{id}` |
| Phase 3C Seat Map & Sample Refresh | **Implemented** | `GET /api/v1/schedules/{scheduleId}/seats`, startup-only `DevSampleScheduleRefresher` |
| Phase 3D Booking Draft Creation & Holds | **Implemented** | `POST /api/v1/bookings/drafts`, 15-min `HELD` holds, lock-first `PESSIMISTIC_WRITE`, 3-attempt collision retry |
| Phase 3E Booking Draft Retrieval | **Implemented** | `GET /api/v1/bookings/current` (`X-Booking-Token`, masked PII, generic `404`, `Cache-Control: no-store`) |
| Phase 3F Security & Operational Hardening | **Implemented** | `application-prod.yml`, safe `prod` logging, per-IP bounded rate limiting, `FOR UPDATE SKIP LOCKED` expiry sweep |
| Phase 3H `V3` payment schema | **Implemented** | `V3__create_payment_schema.sql` (`payments` + `payment_events`, provider-scoped unique keys, `CHECK` constraints, `active_attempt_flag`) |
| Phase 3H payment adapter & simulated provider | **Implemented (non-prod only)** | `PaymentProviderAdapter`, `SimulatedSandboxPaymentProvider`, `PaymentSafetyGuard` (disabled whenever `prod` is active regardless of `APP_DATA_MODE`) |
| Phase 3H payment initiation & status APIs | **Implemented** | `POST/GET /api/v1/bookings/current/payments` (`Idempotency-Key`, `request_fingerprint`, checkout-session recovery, `Cache-Control: no-store`) |
| Phase 3H webhook verification & event processing | **Implemented** | `POST /api/v1/payments/webhooks/{provider}` (HMAC-SHA256, replay window, bounded `413` body size, dedicated rate limit, duplicate digest quarantine) |
| Phase 3H authoritative booking confirmation | **Implemented** | Three-transaction Event Receipt → Stage A → Stage B (`bus_schedules → payment_events` lock order), atomic quarantine race safety |
| Phase 3H late-capture `REFUND_PENDING` protection | **Implemented** | Preserves `captured_at_utc` & routes late/ineligible captures to `REFUND_PENDING` without stealing seats or confirming expired bookings |
| Real payment gateway & live merchant setup | **Deferred** | No provider selected; requires future owner approval, commercial terms, KYC |
| Real refund payout execution | **Deferred** | Only `REFUND_PENDING` obligations are recorded in Phase 3H |
| Cancellation & refund workflows | **Deferred** | Separate future milestone |
| Customer accounts & authentication | **Deferred** | Guest `X-Booking-Token` retained for hackathon |
| Frontend checkout UI & Open Agentic Web layer | **Deferred** | Phases 4–5 |

---

## 2. Existing Architecture Baseline (Verified Against Source)

Verified directly against `development` (`56229d6`) at ADR authoring time (subsequently extended in Phase 3H with `V3__create_payment_schema.sql`, `payments`, `payment_events`, and `BookingConfirmationService` — see [DATABASE_DESIGN.md](DATABASE_DESIGN.md) and [API_DOCUMENTATION.md](API_DOCUMENTATION.md)):

- **Existing `BookingStatus` enum (`V2` `chk_bookings_status`):** `DRAFT`, `EXPIRED`, `CANCELLED`, `CONFIRMED`.
- **Existing `SeatAllocationStatus` enum (`V2` `chk_bseats_status`):** `HELD`, `CONFIRMED`, `RELEASED`, `EXPIRED`.
- **Existing `SeatAvailabilityStatus` DTO enum (`SeatAvailabilityService`):** `AVAILABLE`, `HELD`, `BOOKED` *(note: not `CONFIRMED`; `BOOKED` is the public seat-map state)*.
- **Draft expiry behavior:**
  - `BookingDraftAttemptService` creates `DRAFT` bookings with `expiresAtUtc = nowUtc + app.booking.draft-hold-duration` (default `PT15M`) and `HELD` seat allocations.
  - Lazy reconciliation in `BookingDraftAttemptService` runs inside the schedule-locked `REQUIRES_NEW` transaction before creating new holds: expired `DRAFT` (`expiresAtUtc <= nowUtc`) → `EXPIRED`; stale active (`HELD` or `CONFIRMED`) allocations on `EXPIRED` → `EXPIRED` and on `CANCELLED` → `RELEASED`. Genuinely `CONFIRMED` bookings remain untouched.
  - Scheduled sweep (`BookingExpirySweepService` / `BookingExpirySweepScheduler`, default 60s fixed delay, batch 50) locks `bus_schedules` FIRST using `FOR UPDATE SKIP LOCKED` in ascending `schedule_id` order and transitions expired `DRAFT` + their `HELD` allocations to `EXPIRED`.
  - Read-only `GET /api/v1/bookings/current` and `GET /api/v1/schedules/{id}/seats` never mutate DB state.
- **Locking order invariant:** Always lock **`bus_schedules`** FIRST (`PESSIMISTIC_WRITE`, `5000ms` timeout in writes; `SKIP_LOCKED` `-2` in background sweep) before reading/updating `bookings` or `booking_seats`.
- **Token security:** 256-bit CSPRNG Base64URL token (`43` chars), stored solely as SHA-256 hex digest in `bookings.access_token_hash CHAR(64) UNIQUE`, returned **once** via `X-Booking-Token` header on `201 Created`, verified with `MessageDigest.isEqual`. Malformed and unknown tokens both return identical `404 BOOKING_NOT_FOUND`. `Cache-Control: no-store` applies to every retrieval response (`200/400/404/409/410/429/500`).
- **Database invariants (`V2__create_booking_schema.sql`):**
  - `bookings`: `UNIQUE(display_code)`, `UNIQUE(access_token_hash)`, `UNIQUE(id, schedule_id)`, `CHECK (total_amount_inr >= 0)`, `CHECK (expires_at_utc > created_at_utc)`.
  - `booking_seats`: composite FKs `(booking_id, schedule_id)`, `(booking_id, passenger_id)`, `(schedule_id, bus_id)`, `(seat_id, bus_id)`; stored generated `active_flag` and `active_passenger_flag` (`1` for `HELD`/`CONFIRMED`, `NULL` for `RELEASED`/`EXPIRED`) with `UNIQUE(schedule_id, seat_id, active_flag)` and `UNIQUE(passenger_id, active_passenger_flag)`.
- **Monetary & time conventions:** `DECIMAL(10,2)` / `BigDecimal` for INR (server-computed exclusively from `bus_schedules.base_fare_inr`); `DATETIME(3)` UTC instants via injected `Clock.systemUTC()`; `service_date` in `Asia/Kolkata`.
- **Error handling & rate limiting:** `GlobalExceptionHandler` masks internals (`errorRef` UUID in `prod`, `hibernate.jdbc.log.errors=false`); bounded per-IP in-memory rate limiting protects draft creation (`5/min`) and retrieval (`30/min`) with `O(1)` active-preserving overflow rejection and `1/min` periodic `WARN` summaries.

> **Important codebase constraint discovered during inspection:** `SeatAvailabilityService.resolveStatus()` currently treats any booking status other than `CANCELLED`, `EXPIRED`, and `CONFIRMED` as a `DRAFT` hold controlled by `expiresAtUtc > nowUtc`. Introducing new `BookingStatus` values without updating `SeatAvailabilityService`, `BookingRetrievalService`, `BookingDraftAttemptService`, and `BookingExpirySweepBatchService` together would cause silent inconsistencies.

---

## 3. Business Payment Model Comparison

Routevya currently has **no** operator payment agreements and **no** live payment-provider integration. The owner has selected **Option 1 — Mandatory Online Payment** as Routevya's intended production planning model (recorded in [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md)). The January 2027 hackathon implementation will use **simulated payment only**, and **no real payment provider has been selected**. This planning selection does not mean a production payment gateway or merchant relationship has been implemented or approved. The comparison table below is retained as historical rationale, not as pending owner alternatives.

| Criterion | Option 1: Mandatory Online Payment | Option 2: Pay at Boarding / Operator | Option 3: Hybrid (Per Operator/Route) |
| --- | --- | --- | --- |
| **Core rule** | Booking becomes `CONFIRMED` only after verified online payment capture (or verified sandbox mock capture in dev) | Seat reserved without online payment; customer pays operator at boarding | Operator/route/booking configures `ONLINE` vs. `PAY_AT_BOARDING` |
| **Implementation complexity** | Medium (single authoritative payment flow, webhooks, idempotency, expiry race handling) | Low–Medium (no gateway, but needs anti-abuse limits, no-show release rules, operator verification) | High (dual lifecycles, operator config schema, conditional UX & settlement tracking) |
| **Customer experience** | Familiar, clear instant confirmation once paid; requires checkout completion within hold window | Very low friction; risk of disputes over unconfirmed seats or cash handling | Flexible, but adds UI choice complexity and inconsistent guarantees across routes |
| **Operational risk** | Refunds/late-capture reconciliation required; gateway outage blocks confirmations | High fake/ghost-booking risk, seat hoarding, zero pre-trip revenue guarantee | Highest operational surface (both sets of edge cases and support runbooks) |
| **Security implications** | Strict webhook signature verification, replay protection, zero PAN/CVV storage | Abuse prevention (CAPTCHA/phone verification/rate limits/per-contact caps) | Both online security and offline anti-abuse controls required |
| **External dependencies** | Payment gateway account (or local deterministic `MockPaymentProvider` in dev/hackathon) | None for payment; requires real operator agreements in production | Both gateway and operator policy agreements |
| **Suitability for current stage** | **Strongest fit** for architecture & hackathon/portfolio demonstration using a provider-neutral adapter + sandbox/mock provider | Weak for demonstrating full payment-aware booking integrity | Premature until single-model core flow and operator agreements exist |

---

## 4. Selected Payment Model Planning Default

**Owner-selected planning default (see [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md)):**
- **Intended production model:** Mandatory online payment before booking confirmation (**Option 1**). A `DRAFT` booking or temporary hold is not a confirmed booking, and a browser redirect never proves payment.
- **January 2027 hackathon scope:** Simulated payment only via a **`SimulatedSandboxPaymentProvider`**, gated strictly to explicitly permitted non-production profiles (`dev` / `test` / `SAMPLE` demo mode) and failing safely if accidentally configured for production. It exercises the **same signed-webhook, idempotency, and lock-first confirmation code paths** without processing real money or purchasing paid services. **Simulated payment is not equivalent to a real financial transaction.**
- **Real payment gateway:** **Not selected** and **not part of hackathon scope**. Live gateway onboarding, commercial terms, KYC/merchant setup, and operator agreements are deferred to future production validation.
- **Provider architecture:** Retain the provider-neutral **`PaymentProviderAdapter`** interface so an approved real provider can be added later without rewriting the booking lifecycle.
- Leave `payment_mode` extensible as a future column/enum if Option 3 (Hybrid) is ever needed later — without building speculative dual-lifecycle logic now.

**Why not Option 2 or Option 3 today?**
- Option 2 leaves Routevya vulnerable to seat hoarding without phone/account verification (which does not exist yet) and does not demonstrate payment-aware confirmation security.
- Option 3 doubles the state-machine and testing matrix before a single route has a real operator contract.

---

## 5. Remaining Production Decisions and Validation

The eight planning defaults — separating intended production policy, the simulated-payment-only January 2027 hackathon scope boundary, and provisional commercial/legal/tax items — are recorded in [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md). The table below summarizes what is agreed versus what remains open for future production validation:

| Decision | Current agreed planning position | What remains open |
| --- | --- | --- |
| 1. Business payment model | Mandatory online payment for intended production | No further model selection required for current scope |
| 2. Payment provider | No real provider selected | Vendor, fees, KYC, settlement, onboarding and explicit future approval |
| 3. Seat-hold duration | Strict 15-minute hold; no demo extension | Re-evaluate only if real provider checkout timing justifies a future change |
| 4. Late payment capture | Record verified capture; never confirm expired booking; full refund obligation | Provider-specific refund execution, retries and operational handling |
| 5. Cancellation and refunds | Transparent, operator-aware policy direction | Exact customer cancellation cutoffs, percentages, processing rules and legal/operator validation |
| 6. Taxes and convenience fees | Transparent pricing; no arbitrary demo fees | Production tax treatment, fee structure and accounting validation |
| 7. Hackathon demo mode | Simulated payment only; no real gateway | **Implemented in Phase 3H** (`SimulatedSandboxPaymentProvider`, non-prod only) |
| 8. Customer accounts and authentication | Guest booking first for hackathon; accounts deferred | Future account product design and authentication roadmap |

---

## 6. Booking State Machine

### Design Decision: Keep `Booking.status` Minimal

**Do NOT overload `Booking.status`** with granular payment states (`INITIATED`, `AUTHORIZED`, `CAPTURED`, `REFUND_PENDING`, etc.).
- Existing `BookingStatus` values already represent booking seat-ownership truth cleanly: **`DRAFT`**, **`CONFIRMED`**, **`EXPIRED`**, **`CANCELLED`**.
- Keeping `Booking.status` unchanged avoids breaking `V2__create_booking_schema.sql`'s `chk_bookings_status` constraint, `SeatAvailabilityService.resolveStatus()`, `BookingRetrievalService`, and `BookingExpirySweepBatchService`.
- Payment progress lives in a **dedicated `payments` table** (Section 7 & Section 16).

```mermaid
stateDiagram-v2
    [*] --> DRAFT: POST /api/v1/bookings/drafts (15m hold, seats HELD)
    DRAFT --> CONFIRMED: Verified CAPTURED payment AND seats still HELD & valid (seats -> CONFIRMED)
    DRAFT --> EXPIRED: expires_at_utc <= nowUtc (lazy recon or sweep; seats -> EXPIRED)
    DRAFT --> CANCELLED: Customer cancels draft (future milestone; seats -> RELEASED)
    CONFIRMED --> CANCELLED: Cancellation milestone (future; seats -> RELEASED, refund flow if paid)
    EXPIRED --> [*]
    CANCELLED --> [*]
```

### Booking Transitions

| Source State | Target State | Trigger | Required Validation | Transaction Boundary | Seat-Allocation Effect | Retry / Idempotency |
| --- | --- | --- | --- | --- | --- | --- |
| *(none)* | `DRAFT` | `POST /api/v1/bookings/drafts` *(implemented)* | Schedule future/active, valid seats, server fare | `REQUIRES_NEW`, lock `bus_schedules` FIRST | Insert `HELD` (`active_flag = 1`) | Up to 3 retries on code/hash collision |
| `DRAFT` | `CONFIRMED` | Verified `CAPTURED` payment event *(implemented in Phase 3H)* | Booking is `DRAFT`, `expiresAtUtc > nowUtc`, schedule still `SCHEDULED` & future, every seat still `HELD` on this booking, paid amount == `total_amount_inr` & currency == `INR` | `REQUIRES_NEW`, lock `bus_schedules` FIRST, then `payment_events` (`findByIdForUpdate`) & reload `payments`/`bookings`/`booking_seats` | All booking seats `HELD` → `CONFIRMED` (`active_flag` remains `1`) | Idempotent: already `CONFIRMED` for same payment returns no-op success |
| `DRAFT` | `EXPIRED` | `expires_at_utc <= nowUtc` *(implemented)* | `status = DRAFT` and expired | `REQUIRES_NEW`, lock `bus_schedules` FIRST (`SKIP LOCKED` in sweep) | `HELD` → `EXPIRED` (`active_flag` → `NULL`) | Idempotent |
| `DRAFT` | `CANCELLED` | Customer cancels draft *(future)* | Valid token, booking is `DRAFT` | `REQUIRES_NEW`, lock `bus_schedules` FIRST | `HELD` → `RELEASED` (`active_flag` → `NULL`) | Idempotent |
| `CONFIRMED` | `CANCELLED` | Cancellation workflow / operator cancel *(future)* | Policy eligibility verified | `REQUIRES_NEW`, lock `bus_schedules` FIRST | `CONFIRMED` → `RELEASED` (`active_flag` → `NULL`); opens refund workflow if paid | Idempotent |

### Explicit Term Definitions (Zero Ambiguity)

1. **Successful draft:** Server created a `DRAFT` booking and locked `HELD` seats for 15 minutes (`X-Booking-Token` issued). No payment made; no guaranteed ticket.
2. **Successful payment (`CAPTURED`):** Verified server-to-server proof (signed webhook or provider status query) confirms funds of the exact authoritative INR amount were captured. **Still does NOT by itself prove the seat was still available** if the hold expired concurrently.
3. **Authorized payment (`AUTHORIZED`):** Funds are reserved on the payer's instrument but not yet settled/captured. Must **not** confirm a booking under the recommended single-step capture model (unless owner explicitly approves auth-then-capture).
4. **Confirmed booking (`CONFIRMED`):** Both (a) verified `CAPTURED` payment matches server-calculated `total_amount_inr` and `INR`, AND (b) inside a schedule-locked atomic transaction, the booking is still `DRAFT` (or un-reclaimed within valid hold rules) and all its seats are still `HELD` and transition to `CONFIRMED`.
5. **Failed or expired payment attempt:** Provider reported failure/timeout, or checkout expired before capture. Does **not** confirm the booking. A draft whose `expiresAtUtc` is still in the future may allow a fresh retry attempt (with a new payment attempt record); an expired draft transitions to `EXPIRED`.

> **Hard rule:** A browser redirect, query parameter, or frontend "Payment Successful" screen is **never** authoritative proof of payment.

---

## 7. Separate Payment State Machine

Keep a dedicated `payments` table (one row per **payment attempt**; a booking draft may have multiple historical failed attempts, at most **one** active/in-flight attempt and at most **one** `CAPTURED` payment!).

### Minimal Required States (Option 1 — Mandatory Online Payment)

Not all 10 candidate states are needed in the initial milestone:

| State | Needed Initially? | Meaning |
| --- | --- | --- |
| `INITIATED` | **Yes** | Payment attempt row created locally before/during provider order creation; client idempotency key stored |
| `PENDING` | **Yes** | Provider order/session created; awaiting verified webhook/capture confirmation |
| `CAPTURED` | **Yes** | Authoritative proof confirms exact INR amount captured |
| `FAILED` | **Yes** | Provider explicitly declined/failed, or order creation failed permanently |
| `CANCELLED` | **Yes** | Attempt aborted by user/system or invalidated when draft expired before capture |
| `REFUND_PENDING` | **Yes (safety net)** | Required even before full cancellation UI to track late-capture-after-expiry refunds safely |
| `REFUNDED` | **Yes (safety net)** | Provider confirmed full refund completed |
| `NOT_STARTED` | No | Represented simply by absence of a `payments` row for a `DRAFT` booking |
| `AUTHORIZED` | Optional / Deferred | Needed only if gateway uses two-step auth-then-capture |
| `PARTIALLY_REFUNDED` | Deferred | Needed only when partial cancellation/fee-deducted refunds are implemented |

```mermaid
stateDiagram-v2
    [*] --> INITIATED: Customer clicks Pay (Idempotency-Key)
    INITIATED --> PENDING: Provider order created (provider_order_id stored)
    INITIATED --> FAILED: Provider rejected order creation
    PENDING --> CAPTURED: Verified webhook / query confirms capture
    PENDING --> FAILED: Verified provider failure event
    PENDING --> CANCELLED: Draft expired or attempt cancelled before capture
    CANCELLED --> CAPTURED: Late verified capture webhook arrives (triggers refund!)
    FAILED --> CAPTURED: Late verified capture after transient failure (triggers confirm-or-refund!)
    CAPTURED --> REFUND_PENDING: Late capture cannot confirm seat, OR future cancellation
    REFUND_PENDING --> REFUNDED: Verified provider refund event
    FAILED --> [*]
    REFUNDED --> [*]
```

*Note on `CANCELLED → CAPTURED` and `FAILED → CAPTURED`:* Real payment gateways occasionally deliver delayed capture webhooks after a local timeout or expiry. The state machine MUST record verified reality (`CAPTURED`) rather than dropping the webhook, then immediately route to **atomic confirmation** (if still eligible) or **`REFUND_PENDING`** (if the seat was lost or booking expired) — never silently ignoring a customer's real payment!

---

## 8. Payment Provider Adapter Design

```mermaid
flowchart LR
    Client["Browser / Future Agent"] -->|"X-Booking-Token + Idempotency-Key"| PayCtrl["PaymentController (Phase 3H)"]
    PayCtrl --> PaySvc["PaymentService (Phase 3H)"]
    PaySvc --> Adapter["PaymentProviderAdapter (Interface)"]
    Adapter -.-> Sandbox["SimulatedSandboxPaymentProvider (dev/test only)"]
    Adapter -.-> FutureGW["RealGatewayAdapter (future, owner-approved)"]
    Webhook["Provider Webhook POST"] -->|"Raw body + Signature header"| WhCtrl["PaymentWebhookController (Phase 3H)"]
    WhCtrl --> WhSvc["PaymentWebhookService (Phase 3H)"]
    WhSvc --> Adapter
    WhSvc --> ConfirmSvc["BookingConfirmationService (Phase 3H)"]
    ConfirmSvc --> DB[("MySQL 8.4 (bookings, booking_seats, payments, payment_events)")]
```

| Component (Implemented in Phase 3H) | Responsibility |
| --- | --- |
| `PaymentProviderAdapter` | Provider-neutral port: `createPaymentOrder`, `findPaymentOrderByRef`, `fetchPaymentStatus`, `verifyAndParseWebhook`. Zero booking-entity leakage. *(Refund execution method deferred with live gateway.)* |
| `PaymentService` & `PaymentInitiationTxService` | Validates `X-Booking-Token`, enforces schedule/booking/seat-hold eligibility under schedule lock, computes authoritative INR/paise amount from DB, enforces single active payment attempt per booking, manages `Idempotency-Key` + `request_fingerprint` + checkout-session recovery, and calls adapter **outside** DB locks. |
| `PaymentWebhookService` & `PaymentEventReceiptService` | Enforces bounded payload size and verifies raw-body HMAC/signature & timestamp **before** DB access, persists unique `payment_events` receipt (`RECEIVED`, `payment_id = NULL`, digest only), quarantines conflicting duplicate payload digests atomically, handles out-of-order deliveries, and coordinates Stage A → Stage B. |
| `PaymentScheduleLookupService` | Stage A closed read-only lookup resolving payment and immutable `schedule_id` unambiguously via provider-scoped correlation identifiers. |
| `BookingConfirmationService` | Sole authority allowed to transition `Booking.status` `DRAFT → CONFIRMED` and `BookingSeat.allocationStatus` `HELD → CONFIRMED` inside a `REQUIRES_NEW` transaction locking `bus_schedules` FIRST and `payment_events` SECOND. |
| `PaymentReconciliationJob` | *(Optional future follow-up — not implemented in Phase 3H)* Periodically polls provider status for long-stuck `PENDING` or `REFUND_PENDING` rows if webhooks are delayed or dropped. |

*(Avoid over-engineering: one interface + one sandbox adapter is sufficient until a real gateway is approved.)*

---

## 9. Payment Security Architecture

- **Credential isolation:** Provider API keys, webhook signing secrets, and refund keys live strictly in OS/deployment secrets or local Git-ignored `.env`. Zero secrets in frontend code, `VITE_*` variables, GitHub commits, or documentation.
- **PCI minimization:** Routevya **never** collects, processes, transmits, or stores card PAN, CVV, expiry, or UPI PIN. Payment capture occurs exclusively on provider-hosted checkout/SDK flows.
- **Transport:** HTTPS with verified TLS is mandatory for all production checkout, API, and webhook endpoints.
- **Authoritative amount & currency:** Client-supplied amounts or currency codes are ignored. Backend uses `bookings.total_amount_inr` (`DECIMAL(10,2)` / `BigDecimal`) and fixed currency `INR`. When converting INR to integer minor units (**paise**) for gateway APIs, use exact decimal arithmetic (`amountInr.movePointRight(2).longValueExact()` — **never** `double` or `float`).
- **Verification before confirmation:** Every webhook or status-query response must verify: (1) provider order/payment ID matches a persisted `payments` row, (2) amount in paise equals stored `amount_paise` exactly, and (3) currency equals `INR`.
- **Log & error hygiene:** Never log `X-Booking-Token`, webhook signatures, provider secrets, raw webhook bodies containing PII, or full JDBC exception messages in `prod` (inherits Phase 3F `application-prod.yml` and `errorRef` pattern).
- **Rate limiting (implemented in Phase 3H):** Bounded per-IP in-memory rate limits protect payment initiation (`PAYMENT_INITIATION`), payment status (`PAYMENT_STATUS`), and webhook ingress (`PAYMENT_WEBHOOK`, default `60/min/IP`, paired with bounded `65536`-byte body size and HMAC verification). For future live gateways sharing egress IPs, tune `RATE_LIMIT_PAYMENT_WEBHOOK_MAX_REQUESTS` accordingly.

---

## 10. Webhook Verification

1. Read the **exact raw request bytes** before Jackson deserialization (whitespace/key-order changes invalidate HMAC signatures).
2. Extract provider signature header and timestamp header (where supported by the provider).
3. Verify cryptographic signature using the provider webhook secret and **constant-time comparison** (`MessageDigest.isEqual`).
4. Enforce **replay window** on signed timestamp (e.g., reject timestamps older than `±5 minutes` where the provider includes a timestamp header).
5. On invalid/missing signature: return `401 Unauthorized` (or `400 Bad Request` per provider convention) with generic body and bounded periodic `WARN` logging (reusing Phase 3F's log-amplification protection). Do **not** touch booking or payment tables.
6. **Event receipt (separate short transaction):** After raw-body signature and timestamp verification succeed, parse the verified payload and extract **only allowlisted normalized correlation identifiers** without querying the database. In an independent `REQUIRES_NEW` event-receipt transaction (distinct from Stage A and Stage B below), insert into `payment_events` (`UNIQUE(provider, provider_event_id)`):
   - `provider`, `provider_event_id`, `event_type`, `payload_sha256` (digest only — **no** raw webhook body, signatures, secrets, or sensitive PII stored),
   - `payment_ref` (our stable merchant reference, nullable — when supplied by the provider),
   - `provider_order_id` (nullable — when supplied),
   - `provider_payment_id` (nullable — when supplied),
   - `payment_id = NULL` (always left `NULL` until Stage B verifies the exact target payment),
   - `processing_status = 'RECEIVED'`, and `received_at_utc`.
   **Do NOT read or mutate `payments`, `bookings`, or `booking_seats` inside this event-receipt transaction.** Commit and close it completely before entering Stage A.
7. **Duplicate receipt handling:** If inserting `(provider, provider_event_id)` hits the unique constraint, read the existing `payment_events` row in that short lookup and follow the deterministic recovery rules in Section 11 (`PROCESSED`/`IGNORED` → idempotent `200 OK` no-op; `RECEIVED` → resume Stage A → Stage B using its persisted correlation identifiers; `FAILED_NEEDS_REVIEW` → return safe acknowledgment without guessing or reprocessing blindly).

---

## 11. Idempotency and Duplicate-Event Handling

| Threat / Scenario | Protection Mechanism |
| --- | --- |
| Customer clicks Pay twice | Require `Idempotency-Key` header on payment initiation + `UNIQUE(booking_id, idempotency_key)` + stored `request_fingerprint CHAR(64)` (SHA-256 of canonical request fields) + `UNIQUE(booking_id, active_attempt_flag)`. Matching fingerprint replays the existing `INITIATED`/`PENDING` session; **different** fingerprint for the same `(booking_id, idempotency_key)` returns deterministic `409 Conflict` (`IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST`) |
| Frontend retries after network timeout | Same `Idempotency-Key` + matching `request_fingerprint` returns the existing `INITIATED`/`PENDING` session and reuses the same `payment_ref` instead of creating a duplicate provider order |
| Provider retries same webhook | `UNIQUE(provider, provider_event_id)` in `payment_events`: existing `PROCESSED` or `IGNORED` returns idempotent `200 OK` no-op; existing `RECEIVED` is **not** assumed complete and safely resumes Stage A → Stage B |
| Interrupted processing leaves event in `RECEIVED` | Recovered deterministically after restarts **without raw webhook payloads** via: (1) **provider webhook retry** hitting the existing `RECEIVED` row and resuming Stage A → Stage B, or (2) **scheduled reconciliation sweep** (no broker/Redis/Kafka) that reads persisted normalized correlation identifiers (`payment_ref`, `provider_order_id`, `provider_payment_id`) from aged `RECEIVED` rows, resolves the target payment via provider-scoped lookup, calls `adapter.fetchPaymentStatus(...)` using stable `payment_ref` or `provider_order_id`, and routes only **verified** provider state through Stage A → Stage B. Insufficient or contradictory identifiers are **never guessed** — they transition the event to `FAILED_NEEDS_REVIEW` |
| Webhooks arrive out of order (e.g., `CAPTURED` before `PENDING`, or `FAILED` after `CAPTURED`) | Explicit monotonic transition table: terminal/stronger states (`CAPTURED`, `REFUND_PENDING`, `REFUNDED`) are never downgraded by stale `PENDING`/`FAILED`/`CANCELLED` events; log ignored stale transition at aggregate/debug level |
| App restart or network timeout during provider order call | Persist `payments` row in `INITIATED` with unique stable **`payment_ref`** **before** calling the external provider. Always send **`payment_ref`** as the merchant/idempotency reference on provider-order creation, retries, and post-restart reconciliation queries so duplicate provider payment orders are prevented |
| Two workers process same provider event concurrently | `UNIQUE(provider, provider_event_id)` deduplicates receipt; both workers serialize on `bus_schedules` FIRST in Stage B `REQUIRES_NEW` and **recheck `payment_events.processing_status` after acquiring the lock**. The winner processes and marks `PROCESSED`; the loser sees `PROCESSED`/`IGNORED` and returns an idempotent no-op without repeating effects |
| Payment success arrives after draft expiry | Covered explicitly in Section 12 — records real `CAPTURED` fact, **never** confirms lost seats, and routes to `REFUND_PENDING` (`CAPTURED_AFTER_HOLD_EXPIRY`) |

**Transactional Outbox Evaluation:**
- A full transactional outbox + broker (Kafka/RabbitMQ/Redis) is **NOT required** for Phase 3H.
- Because Routevya is a modular monolith on MySQL 8.4 InnoDB, persisting `payment_events` (`processing_status`: `RECEIVED` for pending/recoverable, `PROCESSED` for completed, `IGNORED` for safely skipped stale/non-actionable events, and `FAILED_NEEDS_REVIEW` for ambiguous/permanent correlation failures that must not be falsely marked `PROCESSED`) + a lightweight scheduled reconciliation/retry sweep (matching Phase 3F's `BookingExpirySweepScheduler` pattern) provides durable recovery with **zero** extra infrastructure or paid services. Transient infrastructure/lock failures leave the event in `RECEIVED` so it remains recoverable; permanent or ambiguous correlation failures transition to `FAILED_NEEDS_REVIEW` for manual inspection. Revisit an outbox only when cross-service async messaging (e.g., SMS/email microservice) is introduced.

---

## 12. Critical Payment / Seat-Expiry Concurrency Strategy

### The Race Scenario

1. Customer A creates `DRAFT` booking B1; seat `L1` is `HELD` for 15 minutes (`expires_at_utc = T+15m`).
2. Customer A starts payment at `T+14m`.
3. Gateway processes payment slowly (completes at `T+15m30s`).
4. At `T+15m01s`, `BookingExpirySweepScheduler` runs and transitions B1 → `EXPIRED`, `L1` → `EXPIRED` (`active_flag = NULL`).
5. At `T+15m10s`, Customer B books seat `L1` (B2 becomes `DRAFT` + `HELD`, or even `CONFIRMED`).
6. At `T+15m30s`, gateway sends verified `CAPTURED` webhook for B1.

### Safe Policy (Non-Negotiable Invariant)

**`CAPTURED` payment NEVER silently confirms an expired booking or steals a seat from Customer B.**

- **Hold lifetime rule:** Payment initiation is permitted only while `booking.status == DRAFT` AND `expiresAtUtc > nowUtc` (with an optional configurable `minCheckoutBuffer`, e.g., `PT2M`, evaluated during Phase 3H implementation).
- **No automatic hold extension in hackathon scope:** Per Decision #3 in [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md), the strict 15-minute hold has **no** automatic demo extension and repeated payment attempts must never extend a hold indefinitely. Re-evaluate only if real provider checkout timing later justifies a bounded change.
- **Expiry sweep interaction (Phase 3H extension):** `BookingExpirySweepBatchService` (and lazy reconciliation in `BookingDraftAttemptService`) continues to acquire `bus_schedules` FIRST (`FOR UPDATE SKIP LOCKED` in the sweep; `PESSIMISTIC_WRITE` in draft writes and confirmation) in ascending `schedule_id` order. When Phase 3H introduces the `payments` table, expiring a `DRAFT` booking inside that same schedule-locked transaction MUST atomically:
  1. Transition `INITIATED` and `PENDING` payment attempts belonging to that booking to `CANCELLED`.
  2. Transition the booking to `EXPIRED`.
  3. Transition its `HELD` seat allocations to `EXPIRED`.
  4. **Never** overwrite or discard a previously verified `CAPTURED`, `REFUND_PENDING`, or `REFUNDED` payment row.
- **Deadlock freedom:** Draft creation, expiry sweep, and confirmation all lock `bus_schedules` FIRST (ascending ID order), and webhook/provider calls never run inside DB locks.

### Exact Three-Transaction Sequence (Event Receipt + Two-Stage Confirmation)

To strictly preserve Routevya's **lock-first invariant** under MySQL 8.4 InnoDB `REPEATABLE READ` (where an earlier ordinary `SELECT` inside the same transaction establishes a consistent-read snapshot before the row lock is acquired), webhook handling MUST be split across **three separate Spring transaction boundaries** (separate Spring beans — **never** self-invocation of a `@Transactional` method). External provider HTTP calls must never execute while holding DB locks.

#### Event Receipt — Persist `payment_events` (`REQUIRES_NEW`, separate bean)
- Runs **after** raw-body HMAC signature and timestamp replay verification succeed; parses only allowlisted correlation identifiers from the verified payload without querying the database.
- Inserts `(provider, provider_event_id)` with `processing_status = 'RECEIVED'`, `event_type`, `payload_sha256` (no raw webhook body, signatures, secrets, or sensitive PII), nullable normalized correlation fields (`payment_ref`, `provider_order_id`, `provider_payment_id`), `payment_id = NULL`, and `received_at_utc`.
- Does **not** read or mutate `payments`, `bookings`, or `booking_seats`.
- **Commits and closes completely** before Stage A begins. If the event already exists as `PROCESSED` or `IGNORED`, return idempotent `200 OK` immediately. If it already exists as `RECEIVED`, proceed to Stage A → Stage B using the persisted correlation identifiers to resume processing.

#### Stage A — Resolve payment & immutable `schedule_id` (separate short read-only transaction)
- Run in a separate `@Transactional(readOnly = true)` lookup bean.
- Resolve the target payment using the persisted provider-scoped correlation identifiers (`payment_ref`, `(provider, provider_order_id)`, `(provider, provider_payment_id)`).
- Verify that the available identifiers resolve **unambiguously to exactly one payment** (if missing, unmatched, or contradictory across identifiers, do **not** guess — mark the event `FAILED_NEEDS_REVIEW` in a separate short transaction and stop).
- Read the immutable `schedule_id` through the `payments → bookings` relationship.
- **Complete and close** this transaction completely before entering Stage B — retain **no** open transaction or snapshot.

#### Stage B — Execute `BookingConfirmationService` (`@Transactional(propagation = Propagation.REQUIRES_NEW)`)
1. Begin with **zero** prior ordinary database reads in this transaction (neither event receipt nor Stage A shares a transaction or snapshot with Stage B).
2. **Acquire `bus_schedules` row lock FIRST** via `findByIdForUpdate(scheduleId)` (`PESSIMISTIC_WRITE`, `5000ms` timeout).
3. **After** acquiring the lock, reload the `payment_events` row, `payments` row, `bookings` row, and all `booking_seats` rows fresh.
4. **Recheck event status under lock:** If `payment_events.processing_status` is already `PROCESSED` or `IGNORED` (e.g., completed by a concurrent worker), return idempotent no-op immediately without repeating any business effect.
5. **Revalidate correlation & relationships:** Confirm `payment_events.provider == payment.provider`, every non-null persisted correlation field (`payment_ref`, `provider_order_id`, `provider_payment_id`) matches the reloaded `payment` row unambiguously, `booking.schedule_id == scheduleId`, and `payment.booking_id == booking.id` (if correlation is contradictory, mark `payment_events` `FAILED_NEEDS_REVIEW` without mutating payment/booking/seat state and return).
6. **Verify payment record:** `amount_paise == booking.total_amount_inr * 100`, `currency == 'INR'`, provider identifiers match, and payment is not already `REFUND_PENDING`/`REFUNDED`.
7. **Record verified capture:** Persist the real `CAPTURED` fact and `captured_at_utc` timestamp (even if the local payment attempt was previously marked `CANCELLED` or `FAILED` by expiry or timeout — never discard verified money movement). Link `payment_events.payment_id = payment.id` **only after** correlation and payment verification succeed.
8. **Idempotency short-circuit:** If `booking.status == CONFIRMED` and linked to this exact `payment_id`, mark `payment_events` `PROCESSED` (`processed_at_utc = nowUtc`) and return success (no-op).
9. **Eligibility gate (strict atomic check):**
   - `booking.status == DRAFT`
   - `booking.expiresAtUtc.isAfter(nowUtc)`
   - `schedule.status == SCHEDULED` and `schedule.departureAtUtc.isAfter(nowUtc)`
   - Every seat row for this booking still has `allocationStatus == HELD` (and matches booking seat count).
10. **Outcome A — Eligible:**
    - Update `booking.status = CONFIRMED`.
    - Update every `booking_seats.allocationStatus = CONFIRMED` (`active_flag` remains `1`).
    - Flush and mark `payment_events` `PROCESSED` (`processed_at_utc = nowUtc`) atomically in the same transaction.
    - Commit!
11. **Outcome B — Not Eligible (late capture after expiry, cancelled booking, cancelled schedule, or seat lost):**
    - Do **NOT** modify `booking.status` (remains `EXPIRED`/`CANCELLED`) or touch Customer B's `booking_seats`!
    - Transition `payment.status = REFUND_PENDING` (recording a **captured-payment refund obligation**, not an uncaptured payment) with:
      - `failure_reason = 'CAPTURED_AFTER_HOLD_EXPIRY'` (when hold expired or seat was released/rebooked), or
      - `failure_reason = 'CAPTURED_BOOKING_INELIGIBLE'` (when booking/schedule is cancelled or otherwise ineligible).
    - Preserve provider transaction reference (`provider_payment_id`), `captured_at_utc`, and full audit history.
    - Flush and mark `payment_events` `PROCESSED` (`processed_at_utc = nowUtc`) atomically in the same transaction (full refund obligation per Decision #4 in [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md); provider-specific refund execution, retries, and operational handling remain future production work).
    - Commit! *(Because both Outcome A and Outcome B commit `CAPTURED` / `REFUND_PENDING` together with `payment_events.processing_status = 'PROCESSED'`, verified customer payments are never rolled back or lost!)*

*Storage-engine backstop:* Existing `UNIQUE(schedule_id, seat_id, active_flag)` and `UNIQUE(passenger_id, active_passenger_flag)` remain completely intact and unchanged.

---

## 13. API Contracts *(Original Phase 3G Design — Implemented in Phase 3H)*

> **Status update:** The three core endpoints below are now **implemented** in Phase 3H (PR #10, `9e756cd`), including `checkoutSessionStatus` (`READY`, `IN_PROGRESS`, `RECOVERY_REQUIRED`, `NOT_APPLICABLE`), dedicated webhook rate limiting (`PAYMENT_WEBHOOK`), and bounded body size (`413 WEBHOOK_PAYLOAD_TOO_LARGE`). See [API_DOCUMENTATION.md](API_DOCUMENTATION.md) for the authoritative live contract.

### 1. Initiate Payment *(Implemented in Phase 3H)*
- `POST /api/v1/bookings/current/payments`
- **Headers:**
  - `X-Booking-Token: <43-char-token>` (required; never in URL)
  - `Idempotency-Key: <client-uuid-or-opaque-key>` (required; max 64 chars)
  - `Cache-Control: no-store` on all responses
- **Request body:** *(empty or `{ "paymentMethodHint": "UPI" }` — **no** amount, currency, or booking ID accepted from client!)*
- **Response (`201 Created`, `200 OK` on idempotent replay, or `202 Accepted` on post-persistence concurrent in-progress retry):**
  `paymentRef`, `bookingDisplayCode`, `provider`, `providerOrderId`, `status` (`INITIATED`/`PENDING`), `amountInr`, `currency` (`"INR"`), `checkoutSession` (real provider session token when eligible and recoverable, otherwise `null` — never fabricated), `checkoutSessionStatus`, `bookingExpiresAtUtc`, `isSample`, `simulated`, `notice`.
- **Errors:** `400` (`MISSING_BOOKING_TOKEN`, `MISSING_IDEMPOTENCY_KEY`, `INVALID_IDEMPOTENCY_KEY`), `404` (`BOOKING_NOT_FOUND` generic for malformed/unknown), `409` (`BOOKING_NOT_DRAFT`, `BOOKING_CANCELLED`, `SCHEDULE_NOT_BOOKABLE`, `SEAT_HOLD_INVALID`, `PAYMENT_ALREADY_IN_PROGRESS`, `PAYMENT_ALREADY_CAPTURED`, `PAYMENT_WINDOW_TOO_SHORT`, `PAYMENT_PROVIDER_ERROR`, `PAYMENT_INITIATION_IN_PROGRESS`, `IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST`), `410` (`BOOKING_DRAFT_EXPIRED`, `SCHEDULE_DEPARTED`), `429` (`RATE_LIMIT_EXCEEDED` + `Retry-After`).

### 2. Retrieve Payment Status *(Implemented in Phase 3H)*
- `GET /api/v1/bookings/current/payments`
- **Headers:** `X-Booking-Token: <43-char-token>` (`Cache-Control: no-store` on all responses)
- **Response (`200 OK`):** `bookingDisplayCode`, `bookingStatus`, `dataMode`, `isSample`, `simulated`, `notice`, `latestPayment` (`paymentRef`, `provider`, `status`, `amountInr`, `currency`, `failureReason`, `updatedAtUtc`, `capturedAtUtc`). Never returns internal DB IDs, provider secrets, or raw webhook payloads.
- **Errors:** `400`, `404` (generic), `429`.

### 3. Provider Webhook Receiver *(Implemented in Phase 3H)*
- `POST /api/v1/payments/webhooks/{provider}`
- **Auth:** **No `X-Booking-Token`** — authenticated strictly by provider webhook HMAC signature header + timestamp replay check against bounded raw request bytes (`413` before HMAC/JSON parsing if oversized; dedicated `PAYMENT_WEBHOOK` rate limit).
- **Response:** `200 OK` (`{ "status": "accepted" }`) for valid new, duplicate, or safely quarantined events; `401 Unauthorized` on invalid signature/timestamp/payload; `404` unknown provider; `413` oversized body; `429` rate-limited.

### 4. Final Confirmation Endpoint? *(Evaluation)*
- **Primary path (recommended):** Confirmation happens **server-side automatically** inside `BookingConfirmationService` when the verified `CAPTURED` webhook is processed — so there is no risk of a customer closing the tab after paying and ending up unconfirmed.
- **Optional polling/sync path (`POST /api/v1/bookings/current/confirm`):** If implemented later, it must **never** accept `"paymentSuccess": true` from the client. At most, it triggers a server-side `adapter.fetchPaymentStatus(...)` check and routes any verified `CAPTURED` result through the exact same `BookingConfirmationService`.

---

## 14. Cancellation and Refund Boundaries (Separate Future Milestone)

Exact customer cancellation cutoffs, percentages, processing rules, and operator-specific exceptions remain provisional future production validation items (see Decision #5 in [PRODUCT_BUSINESS_DECISIONS.md](PRODUCT_BUSINESS_DECISIONS.md) and Section 5 above). Architectural boundaries:
- **Eligibility:** Separate policy evaluator checks `booking.status`, `schedule.departureAtUtc - nowUtc`, and operator-cancellation flag.
- **Booking & seat transition:** `CONFIRMED → CANCELLED` (and `DRAFT → CANCELLED`) releases `booking_seats` to `RELEASED` (`active_flag = NULL`) inside the schedule-locked transaction.
- **Refund initiation:** Separate `refunds` record with unique `(payment_id, idempotency_key)` prevents double refunds; tracks `REFUND_PENDING → REFUNDED` (or `FAILED` for manual review). Verified late payment captures carry a full refund obligation (Decision #4). For operator-cancelled confirmed services, a full customer refund is the agreed policy direction (Decision #5). For customer-initiated cancellations, exact eligibility windows, refund amounts and any partial-refund rules remain provisional pending operator, commercial and legal validation. Provider-specific refund execution and reconciliation are separate implementation concerns.
- **Operator cancellation:** Must support bulk schedule cancellation → releasing seats → queuing `REFUND_PENDING` for every `CONFIRMED` booking on that schedule without blocking DB transactions on external gateway calls.
- **Provider events:** Verified refund webhooks reconcile `REFUND_PENDING → REFUNDED` idempotently.

---

## 15. Open Agentic Web Compatibility

Mapped strictly to the verified project documents ([OPEN_AGENTIC_WEB_INTEGRATION.md](OPEN_AGENTIC_WEB_INTEGRATION.md) and [REQUIREMENTS.md](REQUIREMENTS.md) — no unverified external rules invented):

| Verified Requirement | Architecture Enforcement |
| --- | --- |
| Grounded website capabilities (`website_*` / WebMCP tools) | Agents discover routes, schedules, and seat maps via existing read-only APIs (`cities`, `routes`, `buses/search`, `buses/{id}`, `schedules/{id}/seats`) |
| Explicit user confirmation for write actions | Draft creation (`POST /api/v1/bookings/drafts`), payment initiation, and any confirmation action **require explicit human authorization** — silent booking/payment is forbidden |
| User-controlled inference (BYOK) / zero shared frontend secrets | No payment provider secret keys or privileged backend tokens are ever embedded in `routevya.network.json`, `agent-manifest.json`, or frontend bundles |
| No fabricated payment success | Agents cannot assert payment completion; only signed provider webhooks / server-side adapter queries trigger `BookingConfirmationService` |
| Token & credential privacy | `X-Booking-Token` and payment credentials must never be placed in URLs, agent prompts/memory, or manifest outputs; human user completes checkout directly on the provider UI |
| Auditability | `payments` and `payment_events` store immutable state history, timestamps (UTC), and correlation references without plaintext tokens or raw PII |

---

## 16. Database Design *(Original Phase 3G Specification — Implemented in `V3__create_payment_schema.sql`)*

`V1__init_baseline.sql` and `V2__create_booking_schema.sql` remain **completely unchanged**. Phase 3H added `backend/src/main/resources/db/migration/V3__create_payment_schema.sql` (see [DATABASE_DESIGN.md](DATABASE_DESIGN.md)) implementing:

1. **`payments` table** (InnoDB, `utf8mb4`, `DATETIME(3)` UTC, `DECIMAL(10,2)` + `amount_paise BIGINT`):
   - `id` PK, `payment_ref VARCHAR(40) NOT NULL UNIQUE` — **single stable merchant reference** (sent to the payment provider on order creation, retries, and post-restart reconciliation; no separate `merchant_order_ref` column needed)
   - `booking_id BIGINT NOT NULL FK → bookings(id)`
   - `provider VARCHAR(32) NOT NULL`, `provider_order_id VARCHAR(128) NULL`, `provider_payment_id VARCHAR(128) NULL`
   - **Provider-scoped uniqueness** (preferred over global uniqueness so multiple gateways cannot collide on identical ID formats; MySQL permits multiple `NULL`s):
     - `UNIQUE(provider, provider_order_id)`
     - `UNIQUE(provider, provider_payment_id)`
   - `idempotency_key VARCHAR(64) NOT NULL`, `request_fingerprint CHAR(64) NOT NULL` (SHA-256 of canonical initiation request fields), with `UNIQUE(booking_id, idempotency_key)`. Reusing a key with a mismatched fingerprint returns `409 IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST`.
   - `amount_inr DECIMAL(10,2) NOT NULL CHECK (amount_inr >= 0)`, `amount_paise BIGINT NOT NULL CHECK (amount_paise >= 0)`, `currency CHAR(3) NOT NULL CHECK (currency = 'INR')`
   - **INR/paise consistency invariant:** Enforce `CHECK (amount_paise = ROUND(amount_inr * 100))` in MySQL 8.4 (verify exact expression during Phase 3H `V3` CI) backed by exact `BigDecimal.movePointRight(2).longValueExact()` validation in Java.
   - `status VARCHAR(24) NOT NULL CHECK (status IN ('INITIATED','PENDING','CAPTURED','FAILED','CANCELLED','REFUND_PENDING','REFUNDED'))`
   - `active_attempt_flag TINYINT AS (CASE WHEN status IN ('INITIATED','PENDING','CAPTURED') THEN 1 ELSE NULL END) STORED` with **`UNIQUE(booking_id, active_attempt_flag)`** — enforces at most one in-flight/captured payment per booking while preserving unlimited historical failed/cancelled attempts!
   - `failure_reason VARCHAR(64) NULL` (e.g., `CAPTURED_AFTER_HOLD_EXPIRY`, `CAPTURED_BOOKING_INELIGIBLE` for `REFUND_PENDING` captured-payment refund obligations), `created_at_utc DATETIME(3)`, `updated_at_utc DATETIME(3)`, `captured_at_utc DATETIME(3) NULL`, `is_sample BOOLEAN NOT NULL DEFAULT TRUE`.
2. **`payment_events` table** (idempotent webhook audit log):
   - `id` PK, `provider VARCHAR(32) NOT NULL`, `provider_event_id VARCHAR(128) NOT NULL` (**`UNIQUE(provider, provider_event_id)`**)
   - **Nullable normalized correlation identifiers** (populated during Event Receipt from the verified payload; **non-unique** because one payment can generate multiple distinct provider events):
     - `payment_ref VARCHAR(40) NULL`
     - `provider_order_id VARCHAR(128) NULL`
     - `provider_payment_id VARCHAR(128) NULL`
   - Provider-scoped non-unique lookup indexes (for recovery/reconciliation):
     - `INDEX idx_pevents_provider_order (provider, provider_order_id)`
     - `INDEX idx_pevents_provider_payment (provider, provider_payment_id)`
     - `INDEX idx_pevents_status_received (processing_status, received_at_utc)`
   - `payment_id BIGINT NULL FK → payments(id)` *(remains `NULL` during Event Receipt; linked only in Stage B after correlation and payment verification succeed)*
   - `event_type VARCHAR(64) NOT NULL`, `payload_sha256 CHAR(64) NOT NULL` *(digest only — no raw webhook body, signatures, secrets, or sensitive PII)*
   - `processing_status VARCHAR(24) NOT NULL CHECK (processing_status IN ('RECEIVED','PROCESSED','IGNORED','FAILED_NEEDS_REVIEW'))`
   - `received_at_utc DATETIME(3) NOT NULL`, `processed_at_utc DATETIME(3) NULL`.
3. **Database permissions:** `routevya_migrator` creates additive tables (no `DROP` needed); `routevya_app` continues with DML-only grants (`SELECT, INSERT, UPDATE, DELETE`).

---

## 17. Testing Strategy *(Original Phase 3G Plan — Implemented in Phase 3H; See [TESTING.md](TESTING.md))*

> *Note:* The suites planned below are implemented in `PaymentSafetyGuardTest`, `PaymentCryptoAndMoneyTest`, `PaymentServiceRecoveryTest`, `PaymentApiIntegrationTest`, `PaymentWebhookSecurityApiIntegrationTest`, and `MySqlSchemaIntegrationTest` (`13/13` on MySQL 8.4). Scheduled aged-`RECEIVED` reconciliation remains an optional future follow-up.

- **Unit tests:** INR→paise exact conversion (`BigDecimal`), webhook HMAC verification & replay-window rejection, monotonic state transitions (out-of-order rejection), `SimulatedSandboxPaymentProvider`.
- **H2 API & idempotency tests:** Duplicate `Idempotency-Key` returns same payment session, client-supplied amount ignored, `X-Booking-Token` required & `Cache-Control: no-store` on all responses, generic `404` preserved, `429` rate limiting on payment endpoints.
- **Real MySQL 8.4 integration tests:**
  - `V1 → V2 → V3` upgrade, Hibernate `ddl-auto=validate`, `active_attempt_flag` enforcement + historical failed retry, provider-scoped `UNIQUE(provider, provider_order_id)` / `UNIQUE(provider, provider_payment_id)`, and `amount_paise` vs `amount_inr` `CHECK` constraint.
  - Duplicate `(provider, provider_event_id)` webhook rejection and idempotency-key fingerprint mismatch (`409 IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST`).
  - **Payment-vs-expiry race test (2 threads):** B1 has `PENDING` payment → expiry sweep atomically cancels `PENDING` payment (`CANCELLED`), expires B1 (`EXPIRED`), and clears seat `active_flag` → B2 holds seat → late `CAPTURED` webhook for B1 arrives → assert B1 stays `EXPIRED`, B2 retains `active_flag = 1`, B1 payment records `CAPTURED` facts + `captured_at_utc` and transitions to `REFUND_PENDING` with `failure_reason = 'CAPTURED_AFTER_HOLD_EXPIRY'`.
  - **Expiry sweep protects captured payments:** Verify sweep never cancels or overwrites `CAPTURED`, `REFUND_PENDING`, or `REFUNDED` payment rows.
  - **Event-receipt, correlation & recovery tests (core checks implemented in Phase 3H; scheduled aged-`RECEIVED` sweep remains optional future work):**
    - Verify the event-receipt transaction persists normalized correlation identifiers (`payment_ref`, `provider_order_id`, `provider_payment_id`) and `processing_status = 'RECEIVED'` with `payment_id = NULL`, **without** reading `payments`, `bookings`, or `booking_seats` — and commits before Stage A begins (even if Stage B throws/rolls back).
    - Verify a `RECEIVED` event can be correlated unambiguously to its intended payment via provider-scoped identifiers after an application restart.
    - Verify scheduled reconciliation recovers an aged `RECEIVED` event without raw webhook storage using `payment_ref` / `provider_order_id` and routes verified provider state through Stage A → Stage B.
    - Verify contradictory or insufficient correlation identifiers do **not** guess or process an incorrect payment (event routes to `FAILED_NEEDS_REVIEW`).
    - Verify Stage B's **first** database operation is the `bus_schedules` `FOR UPDATE` row lock (zero prior ordinary reads inside Stage B) and that it revalidates event-to-payment correlation after acquiring the lock before linking `payment_events.payment_id`.
    - Verify a duplicate `PROCESSED` (or `IGNORED`) event returns idempotent `200 OK` and repeats zero business effects.
    - Verify concurrent workers handling the same event serialize on the schedule lock, recheck `payment_events.processing_status`, and never double-confirm a booking or violate seat-allocation constraints.
  - **Concurrent webhook + expiry sweep test:** Verify zero deadlocks with the three-transaction event-receipt + two-stage lock-first `bus_schedules` ordering.

---

## 18. Deployment and Configuration Requirements *(Implemented in Phase 3H; See [ENVIRONMENT_VARIABLES.md](ENVIRONMENT_VARIABLES.md))*

- Env vars implemented in Phase 3H: `PAYMENT_PROVIDER`, `PAYMENT_WEBHOOK_SECRET`, `PAYMENT_MIN_CHECKOUT_BUFFER`, `PAYMENT_WEBHOOK_MAX_SKEW`, `PAYMENT_MAX_WEBHOOK_BODY_BYTES`, `PAYMENT_SANDBOX_ENABLED` (default `false`; `prod` fails startup if enabled or if `provider=SIMULATED`). `PAYMENT_API_KEY` remains deferred until a live provider is selected.
- **`SimulatedSandboxPaymentProvider` production restriction (Decision #7):**
  - `SimulatedSandboxPaymentProvider` MUST be disabled whenever `SPRING_PROFILES_ACTIVE=prod`, **regardless of `APP_DATA_MODE`**.
  - Application startup or configuration validation must fail safely if the simulated provider is explicitly enabled in production.
  - `APP_DATA_MODE` may be an additional restrictive safeguard but must never override the production-profile restriction.
  - Simulated provider access remains limited to explicitly permitted non-production development, test, and demo configurations.
- Enforce HTTPS on webhook ingress and keep `hibernate.jdbc.log.errors=false` in `prod`.

---

## 19. Threats and Failure Scenarios

| Threat / Failure | Mitigation |
| --- | --- |
| Forged webhook / spoofed browser redirect | Raw-body HMAC signature + timestamp check; frontend redirect never authoritative |
| Price tampering (client sends `amount=1`) | Server ignores client amount; compares gateway paise against DB `total_amount_inr` |
| Double charge / double confirmation | `Idempotency-Key`, `UNIQUE(booking_id, active_attempt_flag)`, `UNIQUE(provider, provider_event_id)`, schedule-locked confirmation |
| Silent overbooking on late capture | Two-stage lock-first confirmation re-checks `DRAFT` + `expiresAtUtc` + `HELD` seats under schedule lock; otherwise preserves `CAPTURED` facts and moves to `REFUND_PENDING` (`CAPTURED_AFTER_HOLD_EXPIRY` / `CAPTURED_BOOKING_INELIGIBLE`) |
| Seat hoarding via abandoned checkouts | No indefinite expiry extension; existing Phase 3F rate limit + expiry sweep |
| Secret / token leakage in logs or agent context | Env secrets only, `X-Booking-Token` header only, `payload_sha256` instead of raw webhook PII, Phase 3F `prod` logging rules |
| DB lock contention from slow gateway | External provider HTTP calls strictly **outside** DB transactions/locks |

---

## 20. Implementation Milestones *(Updated Post-Phase-3H)*

1. **Phase 3H — Payment Foundation & Sandbox Flow** — **Completed (PR #10, merged at `9e756cd`):** `V3` migration (`payments`, `payment_events`), `PaymentProviderAdapter`, `SimulatedSandboxPaymentProvider` (non-prod only, fail-safe disabled in `prod`), payment initiation/status/signed-webhook APIs, `BookingConfirmationService` (`bus_schedules → payment_events` locking), duplicate payload-digest quarantine, checkout-session recovery, webhook rate limiting/body-size cap, and real MySQL 8.4 concurrency & late-capture tests.
2. **Phase 4 — Frontend Booking Flow & Demo-Payment Trigger** *(next, pending approval — **not implemented**)*:
   - Frontend: Search → Seat Map → Draft Hold (15m countdown) → Simulated Checkout UI → authoritative status polling (keeping `X-Booking-Token` in ephemeral memory/`sessionStorage`, displaying **`SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED.`**).
   - **Selected demo-payment trigger architecture *(planned, not implemented)*:** Dedicated opt-in non-production backend demo endpoint (unavailable and failing startup safely whenever `SPRING_PROFILES_ACTIVE=prod`). Flow: browser sends predefined outcome (`CAPTURED`, `FAILED`, `PENDING`, or optionally `CANCELLED`) + `X-Booking-Token` → backend authenticates booking, verifies payment ownership and permitted transition, loads authoritative `paymentRef`/order/amount/currency from DB, builds a canonical simulated event with a unique replay-safe event ID, signs it server-side with private `PAYMENT_WEBHOOK_SECRET` (never exposed to frontend; demo-only self-signature, not external provider verification), and invokes **`PaymentWebhookService.handleWebhook(...)`** internally with raw bytes and signature headers (no HTTP loopback, **no** second confirmation pathway). Preserves all Phase 3H invariants (three-tx flow, `bus_schedules → payment_events` lock order, duplicate-digest quarantine, 15m hold, late-capture `REFUND_PENDING`). See [SECURITY.md](SECURITY.md) for security controls.
3. **Phase 5 — Open Agentic Web Layer** *(pending)*: `agent-manifest.json`, HOCON/JSON network, `website_*` discovery/draft tools with explicit human authorization gates.
4. **Phase 6 — Production Hardening, Cancellation/Refunds & Live Gateway** *(deferred; requires explicit owner approval & operator agreements)*: Real gateway adapter, cancellation/refund policies & execution, customer accounts, distributed rate limiting, TLS/cloud deployment.
