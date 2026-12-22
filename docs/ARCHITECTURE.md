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
- `config` — Typed application properties (`AppProperties`) and CORS (`CorsConfig`).
- `controller` — REST endpoints (`HealthController` in Phase 1).
- `service` — Business logic and infrastructure health checks (`HealthService`).
- `dto` — Immutable Java record contracts exposed via JSON (`HealthResponse`).
- `exception` — Centralized error handling (`GlobalExceptionHandler`).
- Future packages (added in Phase 3): `entity`, `repository`, `mapper`, `validation`, `security`, `integration`.

### Frontend (`frontend/`)
Independent SPA built with React 19, TypeScript, Vite, Tailwind CSS v4, and React Router:
- `src/services/` — API client (`apiClient.ts`) and typed endpoint helpers (`healthService.ts`).
- `src/types/` — Shared TypeScript interfaces matching backend DTOs.
- `src/components/` — Reusable UI primitives (`StatusBadge.tsx`).
- `src/pages/` — Route-level views (`FoundationStatusPage.tsx`, `NotFoundPage.tsx`).

### Database
MySQL 8.4 Community Server managed exclusively through versioned **Flyway** migrations in `backend/src/main/resources/db/migration/`. Hibernate `ddl-auto` is set to `validate` so schema changes are explicit and reproducible.
