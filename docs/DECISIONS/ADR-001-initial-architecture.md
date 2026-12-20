# ADR-001: Initial Monorepo & Technology Architecture

- **Status:** Accepted
- **Date:** 2026-12-20

## Context

We are building an Open Agentic Web-compatible intercity bus booking platform on a Windows machine with Java 17 LTS, Node.js 24, MySQL 8.4, and Maven 3.9.15. The backend developer is experienced in Java, Spring Boot, SQL/MySQL, and REST APIs.

## Decision

1. **Monorepo layout** directly inside the workspace root with independently maintainable `backend/` and `frontend/` directories.
2. **Backend:** Modular monolith on **Java 17 LTS + Spring Boot `4.2.1`** (modular starters: `spring-boot-starter-webmvc`, `spring-boot-starter-flyway`, `flyway-mysql`, `springdoc-openapi-starter-webmvc-ui:3.0.3`). Avoids Spring Boot 3.5.x (whose OSS community support ended June 2026) while keeping Java 17 compatibility.
3. **Database:** **MySQL 8.4** with **Flyway** versioned SQL migrations and `hibernate.ddl-auto=validate`.
4. **Configuration:** Native Spring Boot `spring.config.import` for optional local `.env` files (`.env[.properties]`), keeping secrets Git-ignored and allowing OS env vars to override.
5. **Frontend:** **React 19 + TypeScript + Vite + Tailwind CSS v4 + React Router** SPA so it can be deployed statically over HTTPS alongside Open Agentic Web manifests.
6. **Neutral internal identifiers** during Phase 1 pending final confirmation of the replacement public brand name.

## Consequences

- Zero paid services or AI credits required during Phases 1–5.
- Clean separation allows adding the client-side Open Agentic Web layer without altering core booking validation.
- Spring Boot 4.x starter names differ from 3.x (documented in `DEVELOPMENT_SETUP.md`).
