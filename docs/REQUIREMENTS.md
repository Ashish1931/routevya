# Requirements

## Functional Requirements *(Status Reconciled Post-Phase-3H)*

1. Search intercity routes by source city, destination city, and travel date. — *Backend implemented (3B); frontend pending (Phase 4).*
2. Compare available buses (departure/arrival times, duration, operator, bus type, fare, physical capacity/seat availability). — *Backend implemented (3B/3C); frontend pending (Phase 4).*
3. Filter and sort search results. — *Backend implemented (3B); frontend pending (Phase 4).*
4. View bus details, amenities, and seat availability. — *Backend implemented (3B/3C); frontend pending (Phase 4). Route stops remain deferred.*
5. Prepare a **booking draft** with a 15-minute seat hold, and confirm via backend-verified **simulated payment** (no real payment gateway or real money). — *Backend implemented (3D/3E/3H); frontend pending (Phase 4).*
6. Require explicit human confirmation before any consequential write operation. — *Enforced for backend booking confirmation; agent/UI confirmation gates pending (Phases 4–5).*
7. Clearly label demonstration/sample data and simulated payments as non-live. — *Implemented in backend DTOs & Phase 2 homepage; extend to Phase 4 booking UI.*

## Non-Functional Requirements

- **Security:** Input validation, parameterized JPA queries, no hardcoded secrets, environment-separated configuration, explicit CORS, opaque CSPRNG `X-Booking-Token`, `Cache-Control: no-store`, bounded per-IP rate limiting, HMAC-verified webhooks, and fail-closed `prod` guards (SpringDoc & simulated provider disabled in `prod`).
- **Reliability:** Lock-first `PESSIMISTIC_WRITE` transactions, MySQL 8.4 composite FKs/generated active flags, `FOR UPDATE SKIP LOCKED` expiry sweep, and three-transaction webhook confirmation with duplicate payload-digest quarantine (Phases 3A–3H).
- **Maintainability:** Layered modular monolith backend, reusable typed frontend components, versioned Flyway migrations (`V1–V3`).
- **Open Agentic Web Compatibility:** Publish WWAW MVP-compliant static manifests, portable HOCON/JSON network definitions, and grounded `website_*` / WebMCP actions (Phase 5 — pending).
- **Cost Control:** Zero paid services required in Phases 1–5.
