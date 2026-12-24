# Routevya

> **Every intercity route, made effortless.**

Routevya is an independent, Open Agentic Web-compatible intercity bus booking platform built with **React + TypeScript + Vite**, **Java 17 + Spring Boot 4.2**, and **MySQL 8.4 + Flyway**.

Repository: [https://github.com/Ashish1931/routevya](https://github.com/Ashish1931/routevya)

## Current Phase

**Phase 3F — Security & Operational Hardening** (branch `feature/phase-3f-security-ops-hardening`, targeting `development` after Phase 3E merged at `d03e879`):
- **Production-safe logging:** `application-prod.yml` disables Hibernate 7.4 JDBC error logging (`hibernate.jdbc.log.errors=false`), excludes `db/seed`, disables `app.sample-seed.refresh-enabled`, suppresses Spring Boot error details, and `GlobalExceptionHandler` logs only opaque correlation IDs and exception class names in `prod`.
- **Per-IP API rate limiting:** Configurable bounded in-memory limiter (`app.rate-limit.*`) protecting `POST /api/v1/bookings/drafts` (5/min/IP) and `GET /api/v1/bookings/current` (30/min/IP) independently, with strict trusted-proxy resolution (IPv4/IPv6 CIDR, spoofing ignored by default), `429 Too Many Requests` + `Retry-After`, `Cache-Control: no-store` preserved on retrieval `429`s, and per-JVM scope clearly documented.
- **Scheduled expiry sweep:** Configurable background sweep (`app.booking.expiry-sweep.*`, default 60s / batch 50) using `FOR UPDATE SKIP LOCKED` in ascending `schedule_id` order to transition expired `DRAFT` bookings and their `HELD` allocations to `EXPIRED` safely and idempotently.
- **Phase 3E booking draft retrieval** (merged in `development` at `d03e879`): Read-only `GET /api/v1/bookings/current` (`X-Booking-Token`, masked PII, zero internal IDs, generic `404` on malformed/unknown tokens, `Cache-Control: no-store` on every response).
- **Phase 3D booking drafts & seat holds** (merged in `development`): `POST /api/v1/bookings/drafts` (15-minute `HELD` holds, stale-allocation reconciliation, lock-first `PESSIMISTIC_WRITE`, 3-attempt collision retry via `REQUIRES_NEW`, `X-Booking-Token` header-only CSPRNG delivery).
- **Phase 3C seat map & sample refresh** (merged in `development`): `GET /api/v1/schedules/{scheduleId}/seats` (`409 SEAT_LAYOUT_NOT_CONFIGURED`) and startup-only `DevSampleScheduleRefresher` (`@Profile("dev")`).
- **Phase 3B discovery & search APIs** (merged in `development`): `GET /api/v1/cities`, `GET /api/v1/routes`, `GET /api/v1/buses/search`, `GET /api/v1/buses/{id}` (plus `GET /api/v1/health`).
- **Phase 3A database foundation** (merged in `development`): 9 MySQL 8.4 tables, composite FKs, generated active flags, UTC `Clock`, real MySQL 8.4 CI.
- Final confirmation, payment processing, cancellation workflows, seat-hold renewal, frontend booking integration, and Agentic Web integration are deferred to later milestones.

## Repository Structure

```text
.
├── backend/           # Java 17 + Spring Boot REST API (Maven Wrapper)
├── frontend/          # React + TypeScript + Vite + Tailwind CSS v4
├── docs/              # Architecture, setup, API, DB, WWAW, branding, ADRs
├── infrastructure/    # Reserved for future deployment configs
├── scripts/           # Helper scripts (reserved for dev/WWAW tooling)
├── .github/           # Reserved for CI workflows
├── .env.example       # Environment variable template (safe placeholders)
├── docker-compose.yml # Optional local MySQL 8.4 container
├── CONTRIBUTING.md
├── LICENSE
└── README.md
```

## Quick Start (Local Development)

### Prerequisites

- **Java 17 LTS** (`JAVA_HOME` pointing to JDK 17)
- **Node.js 24.x** & **npm**
- **MySQL 8.4 Community Server** running on `localhost:3306` (or Docker with `docker-compose.yml`)

### 1. Configure Local Environment

Copy `.env.example` to `.env` in the project root and set your local `DB_PASSWORD` (never commit `.env`):

```powershell
Copy-Item .env.example .env
```

Create the local database if it does not already exist:

```sql
CREATE DATABASE IF NOT EXISTS bus_booking_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 2. Run the Backend API

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Verify health endpoint: `http://localhost:8080/api/v1/health`

### 3. Run the Frontend App

In a second terminal:

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`.

## Documentation

- [Project Overview](docs/PROJECT_OVERVIEW.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Development Setup](docs/DEVELOPMENT_SETUP.md)
- [Environment Variables](docs/ENVIRONMENT_VARIABLES.md)
- [Database Design](docs/DATABASE_DESIGN.md)
- [API Documentation](docs/API_DOCUMENTATION.md)
- [Open Agentic Web Integration](docs/OPEN_AGENTIC_WEB_INTEGRATION.md)
- [Branding Candidates](docs/BRANDING_CANDIDATES.md)
- [Required User Inputs](docs/REQUIRED_USER_INPUTS.md)
- [Testing Guide](docs/TESTING.md)
- [Security Notes](docs/SECURITY.md)
- [Changelog](docs/CHANGELOG.md)
