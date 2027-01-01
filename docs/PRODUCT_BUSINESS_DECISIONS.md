# Routevya — Product & Business Decisions

> **Status:** Owner-selected planning defaults recorded on **2026-12-24**; implementation status reconciled after **Phase 3H** (PR #10 merged into `development` at `9e756cd55ab4ec15728b5c08c00af743dfc13e0a`).
> **Companion technical ADR:** [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md) (merged in PR #8 at `263cbaa`; core simulated payment architecture implemented in Phase 3H).

## Explicit Payment Scope Statement

> **"Routevya's intended production model is mandatory online payment before booking confirmation. The January 2027 hackathon demonstration will use a simulated payment provider only. No real payment gateway, merchant integration, real-money transaction or payment credential collection is included in the hackathon scope."**

*(A simulated payment demonstration does **not** mean that the intended future business model is pay-at-boarding.)*

---

## Summary Table

| # | Decision Area | Recommended / Selected Outcome | Classification | Implementation Status |
| --- | --- | --- | --- | --- |
| 1 | Business payment model | **Mandatory online payment** before confirmation (production); simulated payment only (hackathon) | Production policy + Hackathon scope boundary | **Implemented for hackathon** via backend-verified simulated payment (Phase 3H); live gateway deferred |
| 2 | Payment gateway / provider | **No real provider selected yet**; `SimulatedSandboxPaymentProvider` for hackathon; retain `PaymentProviderAdapter` | Hackathon scope boundary + Provisional (future provider selection) | `PaymentProviderAdapter` & `SimulatedSandboxPaymentProvider` **implemented** (Phase 3H, non-prod only); real provider not selected/implemented |
| 3 | Seat-hold duration | **Strict 15-minute hold**, no automatic extensions in hackathon; clear checkout countdown | Hackathon scope boundary + Production default (review with live gateway later) | Backend draft hold & expiry sweep **implemented** (Phase 3D/3F/3H); frontend countdown pending (Phase 4) |
| 4 | Late payment capture | **Full refund**, never confirm expired/ineligible booking; record real capture & `REFUND_PENDING`; no auto alternate seat | Production policy + Hackathon simulated scenario | Backend `REFUND_PENDING` obligation & capture-fact persistence **implemented** (Phase 3H); real refund payout deferred |
| 5 | Cancellation & refund policy | **Transparent, operator-aware rules** (full refund on operator cancel; time-based customer rules shown before payment) | Provisional (exact fees/cutoffs require commercial & legal validation) | Policy direction documented only; cancellation & refund execution workflows deferred |
| 6 | Taxes, convenience fees & fares | **Transparent pricing**; no demo convenience fee; sample fares clearly labelled; itemized production pricing | Hackathon scope boundary + Provisional (tax/accounting review required) | Server-side base fare calculation & exact INR→paise checks **implemented** (Phase 3D/3H); production taxes/fees deferred |
| 7 | Hackathon payment demo mode | **Simulated payment only** via `SimulatedSandboxPaymentProvider` (non-prod only, fail-safe in prod) | Firm hackathon scope boundary | Backend order creation (`PENDING`) & signed-webhook processing **implemented** (Phase 3H); customer-facing demo outcome trigger **planned (Phase 4 — not implemented)** |
| 8 | Customer accounts & auth | **Guest booking first** (opaque booking token); optional customer accounts later | Hackathon scope boundary + Future product roadmap | Guest `X-Booking-Token` issuance & retrieval **implemented** (Phase 3D/3E/3H); customer accounts deferred |

---

## Detailed Decisions

### Decision 1 — Business Payment Model
- **Future intended production policy:** Mandatory online payment before a booking is confirmed. A `DRAFT` booking or temporary seat hold is **not** a confirmed booking. Only server-verified payment capture can authorize booking confirmation. A browser redirect or client-side success screen must never confirm a booking.
- **January 2027 hackathon scope:** Simulated payment only — no real payment gateway, no collection or transfer of real money.

### Decision 2 — Payment Gateway / Provider
- **January 2027 hackathon scope:** Use `SimulatedSandboxPaymentProvider` (implemented in Phase 3H, non-production only). Do **not** integrate Stripe, Razorpay, Cashfree, or any live provider. No merchant account, live payment credentials, or real payment API calls.
- **Future production (provisional):** No real provider has been selected. Retain the provider-neutral `PaymentProviderAdapter` architecture from [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md) and select a vendor later after commercial requirements, KYC/onboarding, fees, settlement, and operational needs are reviewed.

### Decision 3 — Seat-Hold Duration
- **Selected default:** Retain the existing strict **15-minute** hold (`app.booking.draft-hold-duration`, default `PT15M`).
- **Hackathon scope:** No automatic hold extensions. Display a clear countdown during checkout (Phase 4). Expire bookings and release held seats strictly via existing server-side rules (Phase 3D lazy reconciliation + Phase 3F expiry sweep). Repeated payment attempts must never extend a hold indefinitely.
- **Provisional future review:** Re-evaluate against real gateway checkout timing and concurrency tests when live integration begins.

### Decision 4 — Late Payment Capture
- **Production policy:** If a payment is genuinely captured after the seat hold expires or the booking is otherwise ineligible:
  - Persist the verified capture as a real payment fact (`CAPTURED` + `captured_at_utc`).
  - **Never** confirm the expired or ineligible booking or displace another customer's seat.
  - Set payment status to `REFUND_PENDING` with `CAPTURED_AFTER_HOLD_EXPIRY` or `CAPTURED_BOOKING_INELIGIBLE`.
  - Initiate a full refund through the provider when live integration exists, keeping retry and reconciliation records for unresolved refunds.
  - Do **not** automatically allocate another seat — any alternative seat requires the customer's explicit agreement.
- **Hackathon scope:** Demonstrate this scenario safely using the simulated provider with zero real money moved.

### Decision 5 — Cancellation and Refund Policy *(Provisional)*
- **Policy direction:**
  - Operator-cancelled confirmed services warrant a full customer refund.
  - Customer-initiated cancellations follow clearly displayed, time-based rules visible **before** payment.
  - Do **not** invent one universal percentage or cutoff for all operators.
- **Provisional validation required:** Exact refund percentages, cutoff windows, processing terms, and operator-specific exceptions must be finalized after commercial agreements and applicable legal review.
- **Hackathon scope:** Policy direction documented only; no complex cancellation/refund engine is included.

### Decision 6 — Taxes, Convenience Fees and Fare Calculation
- **January 2027 hackathon scope:** Use clearly labelled `SAMPLE` fares. Do not add arbitrary convenience fees. Do not claim sample prices include legally calculated taxes. Clearly mark displayed amounts as demonstration prices.
- **Future production (provisional for tax/accounting):** Show base fare, applicable taxes, and platform/convenience fees as separate line items with the final payable amount visible before payment (no hidden fees). Compute authoritative amounts on the backend using exact decimal / integer-paise arithmetic. Final tax and fee treatment requires validation by an appropriate tax/accounting professional before production.

### Decision 7 — Hackathon Payment Demonstration Mode *(Firm Scope Boundary)*
- **Simulated payment only.** `SimulatedSandboxPaymentProvider` (implemented in Phase 3H):
  - Sits behind `PaymentProviderAdapter`.
  - Is enabled **only** in explicitly permitted local, development, test, or demo profiles.
  - Exercises payment state transitions, idempotency, signed webhook processing, and lock-first booking-confirmation rules without real money.
  - Never treats a browser redirect or client-supplied `paymentSuccess=true` as proof of payment.
  - Displays prominently: **`SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED.`**
  - Is disabled in production and fails startup safely if enabled or selected under `prod` (regardless of `APP_DATA_MODE`).
- **Distinction between implemented Phase 3H capabilities and planned Phase 4 demo controls:**
  1. **Simulated payment order creation *(implemented — Phase 3H)*:** `POST /api/v1/bookings/current/payments` creates simulated payment orders initially in **`PENDING`** state.
  2. **Authenticated webhook event processing *(implemented — Phase 3H)*:** `POST /api/v1/payments/webhooks/{provider}` authenticates and processes predefined event outcomes (`PENDING`, `CAPTURED`, `FAILED`, and `CANCELLED`).
  3. **Customer-facing demo outcome trigger controls *(planned — Phase 4, not implemented)*:** No customer-facing endpoint or UI control currently exists to trigger simulated success, failure, pending, or cancellation outcomes. The owner has selected a **dedicated non-production backend demo-payment trigger** that generates and signs simulated events server-side and routes them through the existing `PaymentWebhookService.handleWebhook(...)` pipeline (never exposing `PAYMENT_WEBHOOK_SECRET` to the browser — see [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md#20-implementation-milestones-updated-post-phase-3h) and [FRONTEND_DESIGN.md](FRONTEND_DESIGN.md)).
- Zero real card, UPI, bank, merchant, or payment credentials collected or stored. No actual payment gateway or financial transaction is involved.

### Decision 8 — Customer Accounts and Authentication
- **January 2027 hackathon scope:** Guest booking first — retain the existing high-entropy `X-Booking-Token` retrieval mechanism (Phase 3E). Do not introduce mandatory registration or a full account-management system. Never expose booking tokens in URLs or frontend logs.
- **Future product roadmap:** Add optional customer accounts later (booking history, profile management, repeat bookings), evaluating guest and registered-user journeys while keeping authentication and booking authorization secure and separate.

---

## Implemented vs. Not Implemented Boundary

- **Already implemented (`development` at `9e756cd`):** Phase 3A database foundation (`V2`), Phase 3B discovery/search APIs, Phase 3C seat map & dev sample refresh, Phase 3D draft creation & 15-minute holds, Phase 3E `X-Booking-Token` draft retrieval, Phase 3F `prod` logging/rate limiting/scheduled expiry sweep, Phase 3G architecture ADR (docs), and **Phase 3H simulated payment & authoritative booking confirmation** (`V3` migration with `payments`/`payment_events`, `PaymentProviderAdapter`, non-prod `SimulatedSandboxPaymentProvider`, `PaymentSafetyGuard`, `POST/GET /api/v1/bookings/current/payments`, signed HMAC webhook `POST /api/v1/payments/webhooks/{provider}` with duplicate payload-digest quarantine & race-safe locking, late-capture `REFUND_PENDING` protection, and expiry-sweep cancellation of `INITIATED`/`PENDING` attempts).
- **Not yet implemented / deferred:** Customer-facing simulated-payment outcome trigger endpoint & frontend booking/checkout UI/countdown (**Phase 4**, planned — backend-generated server-signed events), real payment gateway integration & merchant onboarding, real refund payout execution, customer-initiated & operator cancellation workflows, production tax/fee calculation, customer accounts & authentication, and Open Agentic Web runtime/manifests (**Phase 5**).

*(Implementation details: [API_DOCUMENTATION.md](API_DOCUMENTATION.md), [DATABASE_DESIGN.md](DATABASE_DESIGN.md), [TESTING.md](TESTING.md).)*
