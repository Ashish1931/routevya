# Contributing Guide

Thank you for contributing to **Routevya**, an Open Agentic Web-compatible intercity bus booking platform.

## Branching Workflow

- `main`: stable, verified milestones.
- `development`: ongoing integration.
- Feature branches: `feature/<short-description>`, `fix/<short-description>`, `docs/<short-description>`.

## Before Committing

1. Verify no `.env` files, credentials, API keys, or personal data are staged.
2. Run backend tests (`cd backend && .\mvnw.cmd test`).
3. Run frontend build and checks (`cd frontend && npm run build`).
4. Update the relevant documentation in `docs/` when architecture, APIs, database schema, configuration, or behavior changes.
5. Keep commit messages clear and conventional (e.g., `feat:`, `fix:`, `docs:`, `chore:`, `test:`).

## Code & Documentation Standards

- Java 17 LTS backend with DTOs at the API boundary (never return JPA entities directly).
- Keep business logic inside services, not controllers.
- Keep frontend components small, typed, and reusable.
- Clearly distinguish sample/demonstration data from live data.
- Never claim a feature is implemented unless it has been built and verified.
