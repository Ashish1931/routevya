# ADR-002: Public Brand Selection — Routevya

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

The initial working name ("Travena") overlapped with an active travel and tourism agency in the UAE/Gulf region (`travena.ae`). Multiple candidate alternatives were researched (see [BRANDING_CANDIDATES.md](../BRANDING_CANDIDATES.md)).

## Decision

1. Adopt **Routevya** as the final public product identity.
   - **Tagline:** *Every intercity route, made effortless.*
   - **Public GitHub repository:** `https://github.com/Ashish1931/routevya`
2. Keep stable internal technical identifiers (`com.busbooking`, `bus_booking_db`, `backend/pom.xml` `artifactId: bus-booking-api`) untouched during Phase 1 to preserve working code and clean Git history.

## Consequences

- Zero branding conflicts surfaced during preliminary web research (formal legal trademark clearance remains the owner's responsibility prior to commercial launch).
- All user-facing UI, API service display name, README, and documentation now consistently reflect **Routevya**.
