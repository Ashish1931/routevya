# Environment Variables

Copy `.env.example` to `.env` in the repository root for local development. `.env` is Git-ignored and **must never be committed**.

## How Spring Boot Loads `.env`

Spring Boot does **not** automatically parse `.env` files by default. This project explicitly configures:

```yaml
spring:
  config:
    import:
      - optional:file:.env[.properties]
      - optional:file:../.env[.properties]
```

This allows running `.\mvnw.cmd spring-boot:run` from either the repository root or `backend/`. Real OS/cloud environment variables always override `.env` entries.

> **Formatting rule:** Keep lines strictly `KEY=VALUE` with no surrounding quotes and no spaces around `=`.

## Variables Reference

| Variable | Component | Default | Description |
| --- | --- | --- | --- |
| `SERVER_PORT` | Backend | `8080` | HTTP port for Spring Boot API |
| `SPRING_PROFILES_ACTIVE` | Backend | `dev` | Active Spring profile |
| `APP_NAME` | Backend | `Routevya` | Service display name returned in `/api/v1/health` |
| `APP_DATA_MODE` | Backend | `SAMPLE` | Data mode indicator (`SAMPLE` or `LIVE`) |
| `DB_URL` | Backend | `jdbc:mysql://127.0.0.1:3306/bus_booking_db?...` | Full JDBC connection string (local only; use SSL in production) |
| `DB_USERNAME` | Backend | `routevya_app` | Runtime DML-only MySQL username |
| `DB_PASSWORD` | Backend | *(empty)* | Runtime MySQL password — **secret, never commit** |
| `DB_MIGRATION_USERNAME` | Backend (Flyway) | `routevya_migrator` | Flyway DDL migration MySQL username |
| `DB_MIGRATION_PASSWORD` | Backend (Flyway) | *(empty)* | Flyway migration MySQL password — **secret, never commit** |
| `CORS_ALLOWED_ORIGINS` | Backend | `http://localhost:5173,http://127.0.0.1:5173` | Comma-separated allowed browser origins |
| `VITE_API_BASE_URL` | Frontend | `http://localhost:8080/api/v1` | Public backend API base URL (non-secret) |
| `VITE_APP_TITLE` | Frontend | `Routevya — Intercity Bus Travel` | Public UI title |
| `MYSQL_DATABASE` | Docker | `bus_booking_db` | Used only by optional `docker-compose.yml` |
| `MYSQL_ROOT_PASSWORD` | Docker | *(empty)* | Used only by optional `docker-compose.yml` |
| `MYSQL_PORT` | Docker | `3306` | Exposed port for optional local container |

Future AI/Otari variables are intentionally commented out in `.env.example` until Phase 6.
