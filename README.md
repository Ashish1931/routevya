# Routevya

> **Every intercity route, made effortless.**

Routevya is an independent, Open Agentic Web-compatible intercity bus booking platform built with **React + TypeScript + Vite**, **Java 17 + Spring Boot 4.2**, and **MySQL 8.4 + Flyway**.

Repository: [https://github.com/Ashish1931/routevya](https://github.com/Ashish1931/routevya)

## Current Phase

**Phase 3A — Database Foundation** (branch `feature/phase-3a-database-foundation`, targeting `development` after PR #1 merged):
- Flyway `V2__create_booking_schema.sql` (9 MySQL 8.4 tables with composite integrity constraints, UTC `DATETIME(3)`, and stored generated `active_flag`).
- 9 JPA entities, 7 enums, 9 repositories, and authoritative UTC `Clock` (`TimeConfig`).
- Dev-only sample seed data (`db/seed/R__seed_dev_sample_data.sql`) activated only by `SPRING_PROFILES_ACTIVE=dev`.
- Real MySQL 8.4 integration tests (`MySqlSchemaIntegrationTest`) and GitHub Actions `mysql-integration` CI job.
- No REST search/booking controllers, token services, payments, or frontend booking integration yet (deferred to Phases 3B–3E).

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
