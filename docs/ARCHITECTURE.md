# Routevya — Architecture

## High-Level System Architecture

```mermaid
flowchart LR
    User["Traveler (Browser)"] --> FE["Routevya Web (React + TypeScript + Vite)"]
    FE -->|"REST / JSON"| BE["Routevya API (Spring Boot 4.2, Java 17)"]
    BE -->|"JDBC / JPA + Flyway"| DB[("MySQL 8.4")]
    subgraph FutureAgent["Phase 5: Open Agentic Web Layer (Planned)"]
        Manifest["agent-manifest.json / .network.json / .well-known/"]
        Runtime["In-Browser Runtime (BYOK / User Router)"]
        Tools["Grounded website_* / WebMCP Tools"]
        Runtime --> Tools
    end
    Manifest -.-> Runtime
    Tools -.->|"Validated REST Calls"| BE
```

## Module Responsibilities

### Backend (`backend/`)
Clean layered modular monolith (package root: `com.busbooking`):
- `config` — Typed application properties (`AppProperties`, `PaymentProperties`, `RateLimitProperties`, `BookingExpiryProperties`), `TimeConfig`, `SchedulingConfig`, `CorsConfig`, `PaymentSafetyGuard`, `BookingNoStoreInterceptor`, `BookingRateLimitInterceptor`.
- `controller` — REST endpoints (`HealthController`, `CityController`, `RouteController`, `BusController`, `ScheduleController`, `BookingController`, `PaymentController`, `PaymentWebhookController`).
- `service` — Business logic, discovery/search, seat availability, draft holds, retrieval, expiry sweep, rate limiting, and `service/payment/` (provider-neutral `PaymentProviderAdapter`, non-prod `SimulatedSandboxPaymentProvider`, three-transaction confirmation & quarantine).
- `entity` & `repository` — JPA entities, enums, and Spring Data JPA repositories backing Flyway `V1–V3` (`platform_metadata`, 9 booking tables, `payments`, `payment_events`).
- `dto` — Immutable Java record contracts exposed via JSON (`dto/payment/` for payment DTOs).
- `exception` — Centralized error handling (`GlobalExceptionHandler`) with `prod`-safe logging and `errorRef` UUIDs.

### Frontend (`frontend/`)
Independent SPA built with React 19, TypeScript, Vite 8, Tailwind CSS v4, and React Router 7 (Phase 2 homepage & `/status` implemented; booking & simulated checkout UI planned for Phase 4):
- `src/services/` — API client (`apiClient.ts`) and typed endpoint helpers (`healthService.ts`).
- `src/types/` — Shared TypeScript interfaces matching backend DTOs.
- `src/components/` — Reusable UI primitives (`BrandLogo`, `Button`, `Container`, `SectionHeading`, `StatusBadge`, `Navbar`, `Footer`, `BusSearchForm`, `RouteCard`).
- `src/sections/` — Homepage sections (`Hero`, `PopularRoutes`, `WhyRoutevya`, `HowItWorks`, `AgenticWeb`).
- `src/pages/` — Route-level views (`HomePage.tsx`, `FoundationStatusPage.tsx`, `NotFoundPage.tsx`).

### Database
MySQL 8.4 Community Server managed exclusively through versioned **Flyway** migrations in `backend/src/main/resources/db/migration/` (`V1__init_baseline.sql`, `V2__create_booking_schema.sql`, `V3__create_payment_schema.sql`). Hibernate `ddl-auto` is set to `validate` so schema changes are explicit and reproducible. Dev-only sample seeds live separately in `db/seed/`.
