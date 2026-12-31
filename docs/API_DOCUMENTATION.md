# API Documentation

Interactive OpenAPI documentation is available when the backend is running:
- OpenAPI JSON: `GET /api-docs`
- Swagger UI: `/swagger-ui.html`

## Consistent Error Format

Validation/parameter errors (`400`), missing resources (`404`), and unexpected errors (`500`) return:

```json
{
  "timestamp": "2026-12-24T06:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Origin and destination cities must be different."
}
```

Field/constraint violations include an optional `"details"` map. Unexpected server errors always return a safe generic message without stack traces, SQL, or credentials.

---

## Implemented Endpoints

### 1. `GET /api/v1/health` *(Phase 1)*

Checks application status and live JDBC `Connection.isValid(2)` connectivity without exposing credentials, JDBC URLs, or stack traces. Returns `200 OK` when `UP`, `503 Service Unavailable` when `DEGRADED`.

### 2. `GET /api/v1/cities` *(Phase 3B)*

Lists active cities ordered by `name ASC, code ASC`.

- **Optional query parameter:** `q` — trimmed, case-insensitive prefix match against city `name` or `code` (SQL `LIKE` wildcards `%`, `_`, `\` are escaped literally).

**Example:** `GET /api/v1/cities?q=pu` → `200 OK`
```json
[
  {
    "code": "PNQ",
    "name": "Pune",
    "state": "Maharashtra"
  }
]
```

### 3. `GET /api/v1/routes` *(Phase 3B)*

Lists active directed routes where both origin and destination cities are active, sorted deterministically by `origin.name`, `destination.name`, `origin.code`, `destination.code`, and route `id`. Reverse corridors are separate routes.

- **Optional query parameters:** `origin`, `destination` (city codes, case-insensitive). Unknown or inactive supplied city codes return `400 Bad Request`. Valid filters with no matching route return `200 OK` with `[]`.

**Example:** `GET /api/v1/routes?origin=PNQ&destination=BOM` → `200 OK`
```json
[
  {
    "id": 1,
    "origin": { "code": "PNQ", "name": "Pune", "state": "Maharashtra" },
    "destination": { "code": "BOM", "name": "Mumbai", "state": "Maharashtra" },
    "approxDistanceKm": 150,
    "approxDurationMinutes": 210,
    "isSample": true
  }
]
```

### 4. `GET /api/v1/buses/search` *(Phase 3B)*

Searches future `SCHEDULED` departures matching an exact `Asia/Kolkata` `service_date` on active routes and active cities.

- **Required:** `origin`, `destination` (distinct active city codes), `date` (`YYYY-MM-DD`, today or future in `Asia/Kolkata`).
- **Optional:**
  - `busType`: `AC_SLEEPER` | `NON_AC_SLEEPER` | `AC_SEATER` | `NON_AC_SEATER`
  - `maxFare`: inclusive maximum against `baseFareInr` (`>= 0`)
  - `sort`: `departure_asc` (default) | `fare_asc` | `fare_desc` (validated against explicit allowlist; deterministic secondary sort by `departureAtUtc`, `id`)
  - `page`: default `0` (`>= 0`)
  - `size`: default `20` (`1..50`)

> **Transparency & `isSample` provenance rule:** `totalSeats` is **physical bus capacity**, not available seats. `baseFareInr` is the schedule's base fare, not a final seat-specific fare. `isSample` is **`true`** whenever **any** contributing entity is synthetic:
> - `BusSearchResultDto`: `schedule.isSample || bus.isSample || operator.isSample || route.isSample`
> - `BusDetailsDto`: `bus.isSample || operator.isSample`
> - `RouteDto`: `route.isSample`
> `isSample` is `false` only when all contributing entities are non-sample.

**Example:** `GET /api/v1/buses/search?origin=PNQ&destination=BOM&date=2026-12-28&busType=AC_SLEEPER&maxFare=800&sort=fare_asc&page=0&size=20` → `200 OK`
```json
{
  "results": [
    {
      "scheduleId": 1,
      "busId": 1,
      "origin": { "code": "PNQ", "name": "Pune", "state": "Maharashtra" },
      "destination": { "code": "BOM", "name": "Mumbai", "state": "Maharashtra" },
      "operatorName": "Routevya Demo Express",
      "busModel": "Demo AC Sleeper Coach",
      "busType": "AC_SLEEPER",
      "totalSeats": 8,
      "amenities": ["AC", "Reading Light", "Charging Point"],
      "serviceDate": "2026-12-28",
      "departureAtUtc": "2026-12-28T01:30:00Z",
      "arrivalAtUtc": "2026-12-28T05:00:00Z",
      "displayTimezone": "Asia/Kolkata",
      "durationMinutes": 210,
      "baseFareInr": 699.00,
      "isSample": true
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true
}
```

### 5. `GET /api/v1/buses/{id}` *(Phase 3B)*

Returns public bus details with structured amenities and operator name (`totalSeats` = physical capacity only). Returns `404 Not Found` if the bus does not exist, `400 Bad Request` for non-numeric IDs. Never exposes booking records, passenger details, or tokens.

**Example:** `GET /api/v1/buses/1` → `200 OK`
```json
{
  "id": 1,
  "modelName": "Demo AC Sleeper Coach",
  "busType": "AC_SLEEPER",
  "totalSeats": 8,
  "amenities": ["AC", "Reading Light", "Charging Point"],
  "operatorName": "Routevya Demo Express",
  "isSample": true
}
```

### 6. `GET /api/v1/schedules/{scheduleId}/seats` *(Phase 3C)*

Returns a read-only, point-in-time seat map and availability snapshot for a scheduled departure.

- `404 Not Found` — schedule does not exist.
- `400 Bad Request` — non-numeric or non-positive (`<= 0`) `scheduleId`.
- `409 Conflict` (`code: "SEAT_LAYOUT_NOT_CONFIGURED"`) — the bus's declared `totalSeats` does not match the number of configured physical records in `seats` (e.g., `10` declared seats with `0` or `8` seat rows). Missing seat records are never fabricated and partial maps are never returned as complete.

> **Snapshot limitation:** Availability reflects `snapshotAtUtc` only and is **not** a reservation or lock. Concurrent booking requests must be validated and reconciled atomically in Phase 3D when creating a booking draft.

> **Privacy & provenance:** Never exposes passenger names, contact emails/phones, booking IDs, display codes, or access tokens. `isSample` is `true` if any contributing entity (`schedule`, `bus`, `operator`, or `route`) is synthetic.

**Seat status calculation rules (evaluated at injected UTC `Clock`):**
- Physical seats are queried strictly for the schedule's bus, ordered by `deck`, `rowNum`, `colNum`.
- `bus.totalSeats` must equal the physical seat count; otherwise `409 Conflict` (`SEAT_LAYOUT_NOT_CONFIGURED`) is returned.
- Allocations with `RELEASED` or `EXPIRED` status are ignored (`AVAILABLE`).
- Bookings with `CANCELLED` or `EXPIRED` status do not block seats even if a stale allocation row exists (`AVAILABLE`).
- `CONFIRMED` bookings with active allocations resolve to `BOOKED` and do not expire.
- `DRAFT` bookings with `CONFIRMED` allocation resolve defensively to `BOOKED`.
- `DRAFT` bookings with `HELD` allocation resolve to `HELD` only while `expiresAtUtc > snapshotAtUtc`; holds with `expiresAtUtc <= snapshotAtUtc` are treated as expired (`AVAILABLE`).
- Aggregate counts always satisfy `totalSeats == availableSeats + heldSeats + bookedSeats`.

**Example:** `GET /api/v1/schedules/12/seats` → `200 OK` *(all 8 seats shown)*
```json
{
  "scheduleId": 12,
  "scheduleStatus": "SCHEDULED",
  "serviceDate": "2027-01-10",
  "departureAtUtc": "2027-01-10T01:30:00Z",
  "arrivalAtUtc": "2027-01-10T05:00:00Z",
  "timezone": "Asia/Kolkata",
  "busId": 1,
  "busModel": "Demo AC Sleeper Coach",
  "busType": "AC_SLEEPER",
  "operatorName": "Routevya Demo Express",
  "baseFareInr": 699.00,
  "isSample": true,
  "snapshotAtUtc": "2027-01-05T19:00:00Z",
  "totalSeats": 8,
  "availableSeats": 6,
  "heldSeats": 1,
  "bookedSeats": 1,
  "seats": [
    { "seatId": 1, "seatCode": "L1", "deck": "LOWER", "seatType": "SLEEPER", "rowNum": 1, "colNum": 1, "status": "HELD" },
    { "seatId": 2, "seatCode": "L2", "deck": "LOWER", "seatType": "SLEEPER", "rowNum": 1, "colNum": 2, "status": "BOOKED" },
    { "seatId": 3, "seatCode": "L3", "deck": "LOWER", "seatType": "SLEEPER", "rowNum": 2, "colNum": 1, "status": "AVAILABLE" },
    { "seatId": 4, "seatCode": "L4", "deck": "LOWER", "seatType": "SLEEPER", "rowNum": 2, "colNum": 2, "status": "AVAILABLE" },
    { "seatId": 5, "seatCode": "U1", "deck": "UPPER", "seatType": "SLEEPER", "rowNum": 1, "colNum": 1, "status": "AVAILABLE" },
    { "seatId": 6, "seatCode": "U2", "deck": "UPPER", "seatType": "SLEEPER", "rowNum": 1, "colNum": 2, "status": "AVAILABLE" },
    { "seatId": 7, "seatCode": "U3", "deck": "UPPER", "seatType": "SLEEPER", "rowNum": 2, "colNum": 1, "status": "AVAILABLE" },
    { "seatId": 8, "seatCode": "U4", "deck": "UPPER", "seatType": "SLEEPER", "rowNum": 2, "colNum": 2, "status": "AVAILABLE" }
  ]
}
```

**Example incomplete seat layout:** `GET /api/v1/schedules/99/seats` → `409 Conflict`
```json
{
  "timestamp": "2027-01-05T19:00:00Z",
  "status": 409,
  "error": "Conflict",
  "code": "SEAT_LAYOUT_NOT_CONFIGURED",
  "message": "Seat layout is not fully configured for this schedule."
}
```

### 7. `POST /api/v1/bookings/drafts` *(Phase 3D)*

Creates a `DRAFT` booking and holds 1–6 selected seats for **15 minutes** (configurable via `app.booking.draft-hold-duration`, default `PT15M`). No payment is processed and no booking is confirmed.

- **Security & token delivery:** Generates a 256-bit CSPRNG opaque token (`43` URL-safe Base64 characters), stores **only its SHA-256 hex digest** in `bookings.access_token_hash`, and returns the plaintext token **once** via the **`X-Booking-Token`** HTTP response header (`Cache-Control: no-store`). Never included in JSON bodies, URLs, or logs. Numeric `booking.id` and `passenger.id` are never exposed.
- **Server-side pricing:** Any client-supplied fare field is ignored; `totalAmountInr` is always computed from `bus_schedules.base_fare_inr * passengerCount`.
- **Concurrency & stale reconciliation:** Each attempt runs in an isolated `REQUIRES_NEW` transaction (`BookingDraftAttemptService`), acquires a `PESSIMISTIC_WRITE` row lock on the target `bus_schedules` row as the first read, transitions expired `DRAFT` bookings (`expiresAtUtc <= nowUtc`) and **all stale active allocations (`HELD` or `CONFIRMED`)** on `EXPIRED` → `EXPIRED` and `CANCELLED` → `RELEASED` (never touching genuinely `CONFIRMED` bookings or active non-expired `DRAFT` holds), flushes so MySQL generated `active_flag` flips to `NULL`, re-reads active allocations, and persists the new draft + `HELD` allocations atomically.
- **Identifier collision retry:** `BookingDraftService` retries up to **3 fresh attempts** exclusively on `uk_bookings_display_code` or `uk_bookings_access_token_hash` collisions, generating a fresh display code and token per attempt. Failed attempts roll back completely and never return a token; 3 consecutive collisions return `409 Conflict` (`BOOKING_CONFLICT`). Seat conflicts, validation errors, and unrelated integrity errors never trigger retries.

**Request body:**
```json
{
  "scheduleId": 12,
  "contactEmail": "asha@example.com",
  "contactPhone": "+919876543210",
  "passengers": [
    {
      "seatId": 1,
      "fullName": "Asha Kulkarni",
      "age": 29,
      "gender": "FEMALE"
    }
  ]
}
```

**Response:** `201 Created` (`X-Booking-Token: <43-char-token>`, `Cache-Control: no-store`)
```json
{
  "displayCode": "RV-D-8F3K2P",
  "status": "DRAFT",
  "dataMode": "SAMPLE",
  "isSample": true,
  "scheduleId": 12,
  "serviceDate": "2027-01-10",
  "displayTimezone": "Asia/Kolkata",
  "departureAtUtc": "2027-01-10T01:30:00Z",
  "arrivalAtUtc": "2027-01-10T05:00:00Z",
  "totalAmountInr": 699.00,
  "createdAtUtc": "2027-01-05T19:00:00Z",
  "expiresAtUtc": "2027-01-05T19:15:00Z",
  "holdDurationSeconds": 900,
  "seats": [
    {
      "seatId": 1,
      "seatCode": "L1",
      "deck": "LOWER",
      "seatType": "SLEEPER",
      "passengerName": "Asha Kulkarni",
      "fareInr": 699.00
    }
  ],
  "confirmationRequired": true,
  "note": "Booking draft only. Not confirmed and no payment processed. Store X-Booking-Token safely."
}
```

**Error codes:**
- `400 Bad Request` — Bean Validation errors (`passengers` empty or `> 6`, invalid email/phone/age/gender).
- `400 Bad Request` (`DUPLICATE_SEAT_SELECTION`) — same `seatId` repeated in request.
- `400 Bad Request` (`INVALID_SEAT_SELECTION`) — `seatId` does not belong to this schedule's bus.
- `404 Not Found` — schedule does not exist.
- `409 Conflict` (`SCHEDULE_NOT_BOOKABLE`) — schedule is `CANCELLED` or route/origin/destination is inactive.
- `409 Conflict` (`SCHEDULE_DEPARTED`) — schedule departure is `<= nowUtc`.
- `409 Conflict` (`SEAT_LAYOUT_NOT_CONFIGURED`) — bus declared `totalSeats` differs from physical `seats` rows.
- `409 Conflict` (`SEAT_ALREADY_UNAVAILABLE`) — requested seat is actively held or booked.
- `409 Conflict` (`BOOKING_CONFLICT`) — concurrent lock or unique-constraint conflict (safe generic message, never raw SQL).
- `429 Too Many Requests` (`RATE_LIMIT_EXCEEDED`, `Retry-After` header) — per-client-IP rate limit exceeded (default `5` requests per `PT1M` per JVM process; independently tracked from retrieval).

### 8. `GET /api/v1/bookings/current` *(Phase 3E)*

Retrieves a single **active** `DRAFT` booking in a strictly read-only transaction using the opaque bearer token issued by `POST /api/v1/bookings/drafts`.

- **Required request header:** `X-Booking-Token: <43-char-base64url-token>`
  - Never accepted via URL path, query parameter, or request body.
- **Security & caching:**
  - Validates exact 43-character URL-safe Base64 format (`^[A-Za-z0-9_-]{43}$`), hashes with SHA-256, looks up via unique indexed `bookings.access_token_hash`, and verifies with `MessageDigest.isEqual`.
  - Applies `Cache-Control: no-store` via `BookingNoStoreInterceptor` on **every** HTTP outcome (`200`, `400`, `404`, `409`, `410`, `429`, and `500`). Never echoes the token, token hash, unmasked email/phone, or internal database IDs (`booking.id`, `passenger.id`, `seat.id`, `schedule.id`).
  - Never logs tokens, hashes, or raw contact PII.
- **Read-only expiry behavior:** Does **not** mutate booking or seat-allocation rows on GET (Phase 3D lazy reconciliation handles state transitions on subsequent draft creation).

**Response:** `200 OK` (`Cache-Control: no-store`)
```json
{
  "displayCode": "RV-D-8F3K2P",
  "status": "DRAFT",
  "dataMode": "SAMPLE",
  "isSample": true,
  "serviceDate": "2027-01-10",
  "displayTimezone": "Asia/Kolkata",
  "departureAtUtc": "2027-01-10T01:30:00Z",
  "arrivalAtUtc": "2027-01-10T05:00:00Z",
  "createdAtUtc": "2027-01-05T19:00:00Z",
  "expiresAtUtc": "2027-01-05T19:15:00Z",
  "holdDurationSeconds": 900,
  "totalAmountInr": 699.00,
  "contactEmailMasked": "a***@example.com",
  "contactPhoneMasked": "******3210",
  "seats": [
    {
      "seatCode": "L1",
      "deck": "LOWER",
      "seatType": "SLEEPER",
      "allocationStatus": "HELD",
      "passengerName": "Asha Kulkarni",
      "fareInr": 699.00
    }
  ],
  "confirmationRequired": true,
  "note": "Booking draft only. Not confirmed and no payment processed."
}
```

**Error responses (zero passenger data or tokens leaked):**
- `400 Bad Request` (`MISSING_BOOKING_TOKEN`) — header missing or blank.
- `404 Not Found` (`BOOKING_NOT_FOUND`, `"Booking not found."`) — malformed token format **or** unknown well-formed token (identical generic response; input never echoed).
- `410 Gone` (`BOOKING_DRAFT_EXPIRED`) — `DRAFT` with `expiresAtUtc <= nowUtc` or already `EXPIRED`.
- `409 Conflict` (`BOOKING_CANCELLED`) — booking has status `CANCELLED`.
- `409 Conflict` (`BOOKING_NOT_DRAFT`) — booking has non-draft status (e.g. `CONFIRMED`).
- `429 Too Many Requests` (`RATE_LIMIT_EXCEEDED`, `Retry-After` header, `Cache-Control: no-store`) — per-client-IP rate limit exceeded (default `30` requests per `PT1M` per JVM process; independently tracked from draft creation).

### Rate Limiting & Proxy Trust *(Phase 3F)*

`POST /api/v1/bookings/drafts` and `GET /api/v1/bookings/current` are protected by independent, bounded in-memory per-client-IP rate limiters (`app.rate-limit.*`):
- **Defaults:** `5/min/IP` for draft creation, `30/min/IP` for draft retrieval, `max-tracked-clients = 10000` per endpoint bucket.
- **Capacity overflow:** Expired entries are reclaimed first. Active entries are **never** evicted to admit new IPs; when full of active entries, untracked IPs receive `429 RATE_LIMIT_EXCEEDED` with `Retry-After` based on the earliest active window expiration (preserving existing clients' limits and bounding heap memory).
- **Logging:** Controlled periodic `WARN` summary per endpoint bucket (1/min, reporting `suppressedSinceLastLog`), zero IPs/tokens/hashes/PII.
- **Proxy trust:** `X-Forwarded-For` is ignored unless the direct socket peer matches `app.rate-limit.trusted-proxies` (IPv4/IPv6 exact IPs or CIDRs). IPv4-mapped IPv6 CIDRs require prefix `96..128` and normalize to IPv4 `/0..32`. Trusted chains are peeled right-to-left with zero DNS lookups.
- **Scope note:** In-memory rate limits apply **per JVM process** and are not shared across multiple backend replicas.
- **`Retry-After`:** Exposed in CORS (`CorsConfig`) alongside `X-Booking-Token`.

---

### 9. `POST /api/v1/bookings/current/payments` *(Phase 3H — Simulated Payment Only)*

Initiates a simulated payment attempt for an active `DRAFT` booking. **SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED.** No live payment gateway is integrated.

- **Required headers:**
  - `X-Booking-Token: <43-char-base64url-token>` (header only; never in URL)
  - `Idempotency-Key: <client-key>` (non-blank, max 64 chars)
- **Optional JSON body:** `{ "paymentMethodHint": "UPI" }` — authoritative INR amount and currency (`"INR"`) are **always** computed on the server from `bookings.total_amount_inr`; any client-supplied amount, currency, or booking ID is ignored.
- **Idempotency & conflict protection:** Same `(booking_id, idempotency_key)` + matching `request_fingerprint` replays `200 OK` with the existing payment reference and genuine provider checkout session when the booking, schedule, and seat holds remain eligible and the session is recoverable (`checkoutSessionStatus: "READY"`). Never fabricates fake `"REPLAY:"` checkout-session tokens; if the provider cannot recover the original checkout context, returns `checkoutSession: null` with `checkoutSessionStatus: "RECOVERY_REQUIRED"`. If a `PENDING` payment's booking hold has expired, schedule is cancelled/departed, or seat hold is no longer `HELD`, replay suppresses session re-exposure (`checkoutSession: null`, `checkoutSessionStatus: "NOT_APPLICABLE"` — note this does not claim to revoke a session token already issued earlier). Concurrent identical retries return:
  - **`202 Accepted`** (`checkoutSession: null`, `checkoutSessionStatus: "IN_PROGRESS"`, real persisted `paymentRef`) once the first request has persisted `INITIATED` and is calling the provider.
  - **`409 Conflict`** (`code: "PAYMENT_INITIATION_IN_PROGRESS"`, retryable with the same `Idempotency-Key`, no invented `paymentRef` or session) during the narrow pre-persistence window before the first request commits `INITIATED`.
  Reusing the key with a different request returns `409 Conflict` (`IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST`).
- **Response:** `201 Created` (`200 OK` on idempotent replay, `202 Accepted` while initiation is concurrently in progress), `Cache-Control: no-store` on every status (`200`, `201`, `202`, `400`, `404`, `409`, `410`, `429`, `500`).
- **Key errors:** `400` (`MISSING_BOOKING_TOKEN`, `MISSING_IDEMPOTENCY_KEY`, `INVALID_IDEMPOTENCY_KEY`), `404` (`BOOKING_NOT_FOUND` generic), `409` (`BOOKING_NOT_DRAFT`, `BOOKING_CANCELLED`, `SCHEDULE_NOT_BOOKABLE`, `SEAT_HOLD_INVALID`, `PAYMENT_ALREADY_IN_PROGRESS`, `PAYMENT_ALREADY_CAPTURED`, `PAYMENT_WINDOW_TOO_SHORT`, `PAYMENT_PROVIDER_ERROR`, `PAYMENT_INITIATION_IN_PROGRESS`, `IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST`), `410` (`BOOKING_DRAFT_EXPIRED`, `SCHEDULE_DEPARTED`), `429` (`RATE_LIMIT_EXCEEDED` + `Retry-After`).

### 10. `GET /api/v1/bookings/current/payments` *(Phase 3H — Simulated Payment Only)*

Returns the booking's current status and latest payment summary (nullable `latestPayment` if no attempt exists yet), including `simulated: true` and `notice: "SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED."`. Always sets `Cache-Control: no-store`; zero internal DB IDs, tokens, or secrets returned.

### 11. `POST /api/v1/payments/webhooks/{provider}` *(Phase 3H — Simulated Provider Only)*

Receives signed provider payment events (`SIMULATED` only in non-production profiles; disabled whenever `SPRING_PROFILES_ACTIVE=prod`).

- **Auth & ingress protection:** Raw-body HMAC-SHA256 (`X-Payment-Signature`) + timestamp replay window (`X-Payment-Timestamp`, ±5 min default), dedicated single-instance/per-JVM rate-limit bucket (`PAYMENT_WEBHOOK`, default `60/min/IP`), and bounded body reading (`app.payment.max-webhook-body-bytes`, default `65536` bytes) rejecting oversized payloads with `413` before signature verification or JSON parsing. No `X-Booking-Token` required or accepted.
- **Processing & duplicate integrity:** Verifies size and signature before any DB read → Event Receipt (`REQUIRES_NEW`, `RECEIVED`, normalized correlation fields, `payment_id = NULL`, digest only). Duplicate `(provider, provider_event_id)` receipts compare stored `payload_sha256` against the incoming payload digest; identical `RECEIVED` events resume cleanly, while conflicting digests are quarantined (`FAILED_NEEDS_REVIEW` on `RECEIVED`, never overwriting `PROCESSED`/`IGNORED` and never mutating payments/bookings) → Stage A (closed read-only payment & `schedule_id` lookup) → Stage B (`REQUIRES_NEW`, `bus_schedules` lock FIRST, revalidates correlation/amount/currency/eligibility, commits `CONFIRMED` or `REFUND_PENDING` for late captures).
- **Responses:** `200 OK` (`{ "status": "accepted" }`) for valid new, duplicate, or safely quarantined events; `401 Unauthorized` (`INVALID_WEBHOOK_SIGNATURE`, `WEBHOOK_TIMESTAMP_OUT_OF_RANGE`, `INVALID_WEBHOOK_PAYLOAD`) on invalid requests; `404 Not Found` (`PAYMENT_PROVIDER_NOT_FOUND`) for unknown providers; `413 Payload Too Large` (`WEBHOOK_PAYLOAD_TOO_LARGE`) on oversized payloads; `429 Too Many Requests` (`RATE_LIMIT_EXCEEDED` + `Retry-After`) when webhook rate limit is exceeded.

---

## Planned / Deferred Functionality (Not Implemented)

- Live payment gateway integration (Stripe/Razorpay/etc. — requires owner approval, KYC, and operator agreements)
- Real refund execution (only `REFUND_PENDING` obligations are recorded in Phase 3H)
- Customer-initiated & operator cancellation workflows
- Seat-hold renewal
- Frontend booking/checkout UI (Phase 4)
- Customer accounts & authentication
- Open Agentic Web integration (Phase 5)

*(Note: Scheduled expiry sweep was implemented in Phase 3F, and simulated payment/confirmation APIs were implemented in Phase 3H.)*
