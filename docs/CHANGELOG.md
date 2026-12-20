# Changelog

All notable changes to this project will be documented in this file.

## [0.1.0] - 2026-12-20 — Phase 1 Foundation

### Added
- Monorepo structure (`backend/`, `frontend/`, `docs/`, `infrastructure/`, `scripts/`, `.github/`).
- Java 17 + Spring Boot `4.2.1` backend with Maven Wrapper, Flyway (`V1__init_baseline.sql`), MySQL 8.4 config, CORS, typed properties, global error handler, OpenAPI/Swagger, and `GET /api/v1/health`.
- React 19 + TypeScript + Vite + Tailwind CSS v4 + React Router frontend displaying live backend and database health.
- Unit tests (`HealthServiceTest`, `HealthControllerTest`).
- `.gitignore`, `.env.example`, `docker-compose.yml`, `LICENSE`, `CONTRIBUTING.md`, `README.md`.
- Initial documentation set and ADR-001.
- Brand-alternative research (`docs/BRANDING_CANDIDATES.md`) retiring the earlier working name.
