# Routevya

> **Every intercity route, made effortless.**

Routevya is an independent, Open Agentic Web-compatible intercity bus booking platform built with **React + TypeScript + Vite**, **Java 17 + Spring Boot 4.2**, and **MySQL 8.4 + Flyway**.

Repository: [https://github.com/Ashish1931/routevya](https://github.com/Ashish1931/routevya)

## Current Phase

**Phase 2 — Design System, Homepage & Hardening** (PR #1 targeting `development`, CI passing):
- `/` — Responsive Routevya homepage with custom design system, sample route cards, validated search preview form, and Open Agentic Web roadmap.
- `/status` — Live Spring Boot + MySQL 8.4 health diagnostic (verified locally: `status: UP`, `database.status: UP`, `product: MySQL`).
- Database & security: ACL-protected temp option-file MySQL setup (`scripts/setup-local-mysql.ps1`), separated `routevya_app` (DML) and `routevya_migrator` (Flyway DDL) accounts verified against `bus_booking_db`, Flyway `V1` applied.
- Automated CI: GitHub Actions frontend and backend jobs (`.github/workflows/ci.yml`) verified passing on PR #1.
- Phase 3 design refined and awaiting approval: [docs/PHASE_3_DESIGN.md](docs/PHASE_3_DESIGN.md) (no Phase 3 code implemented yet).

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
