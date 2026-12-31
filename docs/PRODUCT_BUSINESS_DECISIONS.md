# Routevya — Product & Business Decisions

> **Status:** Owner-selected planning defaults recorded on **2026-12-24** (documentation only — **no** payment processing, simulated provider, cancellation engine, or authentication system is implemented yet).
> **Companion technical ADR:** [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md) (merged in PR #8 at `263cbaa`).

## Explicit Payment Scope Statement

> **"Routevya's intended production model is mandatory online payment before booking confirmation. The January 2027 hackathon demonstration will use a simulated payment provider only. No real payment gateway, merchant integration, real-money transaction or payment credential collection is included in the hackathon scope."**

*(A simulated payment demonstration does **not** mean that the intended future business model is pay-at-boarding.)*

---

## Summary Table

| # | Decision Area | Recommended / Selected Outcome | Classification | Implementation Status |
| --- | --- | --- | --- | --- |
| 1 | Business payment model | **Mandatory online payment** before confirmation (production); simulated payment only (hackathon) | Production policy + Hackathon scope boundary | Not implemented |
| 2 | Payment gateway / provider | **No real provider selected yet**; `SimulatedSandboxPaymentProvider` for hackathon; retain `PaymentProviderAdapter` | Hackathon scope boundary + Provisional (future provider selection) | Not implemented |
| 3 | Seat-hold duration | **Strict 15-minute hold**, no automatic extensions in hackathon; clear checkout countdown | Hackathon scope boundary + Production default (review with live gateway later) | Draft hold **implemented** (Phase 3D/3F); checkout UI not implemented |
| 4 | Late payment capture | **Full refund**, never confirm expired/ineligible booking; record real capture & `REFUND_PENDING`; no auto alternate seat | Production policy + Hackathon simulated scenario | Not implemented |
| 5 | Cancellation & refund policy | **Transparent, operator-aware rules** (full refund on operator cancel; time-based customer rules shown before payment) | Provisional (exact fees/cutoffs require commercial & legal validation) | Not implemented |
| 6 | Taxes, convenience fees & fares | **Transparent pricing**; no demo convenience fee; sample fares clearly labelled; itemized production pricing | Hackathon scope boundary + Provisional (tax/accounting review required) | Server-computed base fare **implemented** (Phase 3D); taxes/fees not implemented |
| 7 | Hackathon payment demo mode | **Simulated payment only** via `SimulatedSandboxPaymentProvider` (non-prod only, fail-safe in prod) | Firm hackathon scope boundary | Not implemented |
| 8 | Customer accounts & auth | **Guest booking first** (opaque booking token); optional customer accounts later | Hackathon scope boundary + Future product roadmap | Token retrieval **implemented** (Phase 3E); accounts not implemented |

---

## Detailed Decisions

### Decision 1 — Business Payment Model
- **Future intended production policy:** Mandatory online payment before a booking is confirmed. A `DRAFT` booking or temporary seat hold is **not** a confirmed booking. Only server-verified payment capture can authorize booking confirmation. A browser redirect or client-side success screen must never confirm a booking.
- **January 2027 hackathon scope:** Simulated payment only — no real payment gateway, no collection or transfer of real money.

### Decision 2 — Payment Gateway / Provider
- **January 2027 hackathon scope:** Use `SimulatedSandboxPaymentProvider` (when implemented in Phase 3H). Do **not** integrate Stripe, Razorpay, Cashfree, or any live provider. No merchant account, live payment credentials, or real payment API calls.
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
- **Simulated payment only.** When implemented in Phase 3H, `SimulatedSandboxPaymentProvider` must:
  - Sit behind `PaymentProviderAdapter`.
  - Be enabled **only** in explicitly permitted local, development, test, or demo profiles.
  - Support deterministic success, failure, and pending outcomes.
  - Exercise the exact same payment state transitions, idempotency, signed webhook processing, and lock-first booking-confirmation rules expected of a real provider.
  - Never treat a browser redirect or client-supplied `paymentSuccess=true` as proof of payment.
  - Display prominently: **`SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED.`**
  - Be disabled in production and fail safely if accidentally configured for production.
- Zero real card, UPI, bank, merchant, or payment credentials collected or stored.

### Decision 8 — Customer Accounts and Authentication
- **January 2027 hackathon scope:** Guest booking first — retain the existing high-entropy `X-Booking-Token` retrieval mechanism (Phase 3E). Do not introduce mandatory registration or a full account-management system. Never expose booking tokens in URLs or frontend logs.
- **Future product roadmap:** Add optional customer accounts later (booking history, profile management, repeat bookings), evaluating guest and registered-user journeys while keeping authentication and booking authorization secure and separate.

---

## Implemented vs. Not Implemented Boundary

- **Already implemented (`development` at `263cbaa`):** Phase 3A database foundation (`V2`), Phase 3B discovery/search APIs, Phase 3C seat map & dev sample refresh, Phase 3D draft creation & 15-minute holds, Phase 3E `X-Booking-Token` draft retrieval, Phase 3F `prod` logging/rate limiting/scheduled expiry sweep, and Phase 3G architecture ADR (docs only).
- **Not yet implemented:** `SimulatedSandboxPaymentProvider`, `payments`/`payment_events` (`V3` migration), payment initiation/status/webhook APIs, final booking confirmation, cancellation/refund execution, checkout UI, customer accounts, and live payment gateway integration.
