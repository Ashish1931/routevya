# Routevya

> **Every intercity route, made effortless.**

Routevya is an independent, Open Agentic Web-compatible intercity bus booking platform built with **React + TypeScript + Vite**, **Java 17 + Spring Boot 4.2**, and **MySQL 8.4 + Flyway**.

Repository: [https://github.com/Ashish1931/routevya](https://github.com/Ashish1931/routevya)

## Latest Completed Phase & Project Status

- **Completed & merged in `development` (`9e756cd`):** **Phase 3H — Simulated Payment & Booking Confirmation** (PR #10) — the latest completed phase.
- **Next planned milestone:** **Phase 4** — Full-stack frontend booking & simulated checkout UI (including a planned non-production backend demo-payment trigger; **not yet implemented**).
- **Subsequent milestone:** **Phase 5** — Open Agentic Web (WWAW) integration (**not yet implemented**).
- **Pending for submission:** Public HTTPS deployment & hackathon submission preparation (no paid services without explicit owner approval).

### Phase 3H & Earlier Completed Summary (`development` at `9e756cd`)
- **Simulated payment only (`SIMULATED`):** Implements `V3__create_payment_schema.sql` (`payments` + `payment_events`), provider-neutral `PaymentProviderAdapter`, non-prod `SimulatedSandboxPaymentProvider` (fail-safe disabled whenever `SPRING_PROFILES_ACTIVE=prod` regardless of `APP_DATA_MODE`), `POST/GET /api/v1/bookings/current/payments` (`X-Booking-Token`, `Idempotency-Key`, `request_fingerprint`, real checkout-session recovery, ineligible `PENDING` replay suppression, `Cache-Control: no-store`), signed HMAC webhook `POST /api/v1/payments/webhooks/{provider}` (dedicated rate limit, bounded `413` body size, duplicate payload-digest quarantine), three-transaction Event Receipt → Stage A → Stage B lock-first `BookingConfirmationService` (`bus_schedules → payment_events`), late-capture `REFUND_PENDING` protection, SpringDoc disabled in `prod`, and expiry-sweep cancellation of `INITIATED`/`PENDING` attempts. **NO real payment gateway or real money is transferred.**
- **Phase 3G ADR & Product Decisions** (merged in `development` via PR #8 `263cbaa` & PR #9 `ab960c7`): payment/confirmation ADR and 8 owner-selected planning defaults.
- **Phase 3F security & operational hardening** (merged in `development` at `56229d6`): `application-prod.yml`, safe `prod` logging, bounded per-IP rate limiting, and `FOR UPDATE SKIP LOCKED` expiry sweep.
- **Phase 3E booking draft retrieval** (merged in `development` at `d03e879`): Read-only `GET /api/v1/bookings/current` (`X-Booking-Token`, masked PII, zero internal IDs, generic `404`, `Cache-Control: no-store`).
- **Phase 3D booking drafts & seat holds** (merged in `development`): `POST /api/v1/bookings/drafts` (15-minute `HELD` holds, stale-allocation reconciliation, lock-first `PESSIMISTIC_WRITE`, 3-attempt collision retry via `REQUIRES_NEW`, `X-Booking-Token` header-only CSPRNG delivery).
- **Phase 3C seat map & sample refresh** (merged in `development`): `GET /api/v1/schedules/{scheduleId}/seats` (`409 SEAT_LAYOUT_NOT_CONFIGURED`) and startup-only `DevSampleScheduleRefresher` (`@Profile("dev")`).
- **Phase 3B discovery & search APIs** (merged in `development`): `GET /api/v1/cities`, `GET /api/v1/routes`, `GET /api/v1/buses/search`, `GET /api/v1/buses/{id}` (plus `GET /api/v1/health`).
- **Phase 3A database foundation** (merged in `development`): 9 MySQL 8.4 tables, composite FKs, generated active flags, UTC `Clock`, real MySQL 8.4 CI.
- Live payment gateway integration, cancellation/refund execution, seat-hold renewal, frontend booking/checkout UI, customer accounts, and Agentic Web integration remain deferred.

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
