# Routevya

> **Every intercity route, made effortless.**

Routevya is an independent, Open Agentic Web-compatible intercity bus booking platform built with **React + TypeScript + Vite**, **Java 17 + Spring Boot 4.2**, and **MySQL 8.4 + Flyway**.

Repository: [https://github.com/Ashish1931/routevya](https://github.com/Ashish1931/routevya)

## Current Phase

**Phase 3C — Sample Data Refresh & Seat Map / Availability API** (branch `feature/phase-3c-seat-availability-api`, targeting `development` after Phase 3B merged at `9d090f0`):
- **Development sample data refresh:** `DevSampleScheduleRefresher` (`@Profile("dev")` + `app.sample-seed.refresh-enabled=true`) runs once at startup to populate future `is_sample = TRUE` schedules across `PNQ→BOM`, `BOM→PNQ`, `PNQ→GOI`, and `PNQ→BLR` using `Asia/Kolkata` service dates and UTC timestamps (restart a long-running dev server to roll the window forward). Never runs in production.
- **Seat map & availability API:** Read-only `GET /api/v1/schedules/{scheduleId}/seats` returning physical layout, point-in-time seat status (`AVAILABLE`, `HELD`, `BOOKED`), and reconciled counts with zero passenger/PII leakage.
- **Phase 3B discovery & search APIs** (merged in `development`): `GET /api/v1/cities`, `GET /api/v1/routes`, `GET /api/v1/buses/search`, `GET /api/v1/buses/{id}` (plus `GET /api/v1/health`).
- **Phase 3A database foundation** (merged in `development`): 9 MySQL 8.4 tables, composite FKs, generated active flags, UTC `Clock`, real MySQL 8.4 CI.
- Booking drafts, seat locking, opaque tokens, payments, agentic integration, and frontend API wiring are deferred to Phase 3D+.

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
