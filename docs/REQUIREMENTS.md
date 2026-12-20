# Requirements

## Functional Requirements (Planned)

1. Search intercity routes by source city, destination city, and travel date.
2. Compare available buses (departure/arrival times, duration, operator, bus type, fare, available seats).
3. Filter and sort search results.
4. View bus details, amenities, route stops, and interactive seat availability.
5. Prepare a **booking draft** (distinct from a confirmed booking; no payment processing in initial version).
6. Require explicit human confirmation before any consequential write operation.
7. Clearly label demonstration/sample data as non-live.

## Non-Functional Requirements

- **Security:** Input validation, parameterized JPA queries, no hardcoded secrets, environment-separated configuration, explicit CORS.
- **Reliability:** Transactional seat-availability checks and duplicate-seat prevention (Phase 3).
- **Maintainability:** Layered modular monolith backend, reusable typed frontend components, versioned Flyway migrations.
- **Open Agentic Web Compatibility:** Publish WWAW MVP-compliant static manifests, portable HOCON/JSON network definitions, and grounded `website_*` / WebMCP actions (Phase 5).
- **Cost Control:** Zero paid services required in Phases 1–5.
