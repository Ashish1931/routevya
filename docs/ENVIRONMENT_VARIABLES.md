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
| `BOOKING_DRAFT_HOLD_DURATION` | Backend | `PT15M` | ISO-8601 duration for `DRAFT` seat holds |
| `BOOKING_EXPIRY_SWEEP_ENABLED` | Backend | `true` | Enables background expiry sweep for abandoned drafts |
| `BOOKING_EXPIRY_SWEEP_INTERVAL_MS` | Backend | `60000` | Fixed delay (ms) between expiry sweep runs |
| `BOOKING_EXPIRY_SWEEP_INITIAL_DELAY_MS` | Backend | `30000` | Initial delay (ms) before first expiry sweep |
| `BOOKING_EXPIRY_SWEEP_BATCH_SIZE` | Backend | `50` | Maximum expired `DRAFT` rows processed per sweep |
| `RATE_LIMIT_ENABLED` | Backend | `true` | Enables per-client-IP in-memory API rate limiting |
| `RATE_LIMIT_MAX_TRACKED_CLIENTS` | Backend | `10000` | Hard cap on tracked client IPs per endpoint bucket |
| `RATE_LIMIT_TRUSTED_PROXIES` | Backend | *(empty)* | Comma-separated trusted proxy IPv4/IPv6 IPs or CIDRs allowed to supply `X-Forwarded-For` |
| `RATE_LIMIT_DRAFT_CREATION_MAX_REQUESTS` | Backend | `5` | Max `POST /api/v1/bookings/drafts` requests per IP per window |
| `RATE_LIMIT_DRAFT_CREATION_WINDOW` | Backend | `PT1M` | ISO-8601 window for draft-creation rate limit |
| `RATE_LIMIT_DRAFT_RETRIEVAL_MAX_REQUESTS` | Backend | `30` | Max `GET /api/v1/bookings/current` requests per IP per window |
| `RATE_LIMIT_DRAFT_RETRIEVAL_WINDOW` | Backend | `PT1M` | ISO-8601 window for draft-retrieval rate limit |
| `RATE_LIMIT_PAYMENT_WEBHOOK_MAX_REQUESTS` | Backend | `60` | Max `POST /api/v1/payments/webhooks/{provider}` requests per IP per window (per JVM / single-instance) |
| `RATE_LIMIT_PAYMENT_WEBHOOK_WINDOW` | Backend | `PT1M` | ISO-8601 window for payment-webhook rate limit |
| `PAYMENT_PROVIDER` | Backend | *(empty; `SIMULATED` in `dev`)* | Active payment provider code (no real gateway configured) |
| `PAYMENT_SANDBOX_ENABLED` | Backend | `false` (`true` in `dev`) | Enables `SimulatedSandboxPaymentProvider`; **startup fails if `true` when `prod` profile is active** |
| `PAYMENT_WEBHOOK_SECRET` | Backend | *(empty; local-only placeholder in `dev`)* | HMAC-SHA256 secret for webhook signature verification — **never commit live secrets** |
| `PAYMENT_WEBHOOK_MAX_SKEW` | Backend | `PT5M` | Maximum allowed webhook timestamp replay skew |
| `PAYMENT_MIN_CHECKOUT_BUFFER` | Backend | `PT0S` | Minimum remaining hold time required to initiate payment (default strict 15m window) |
| `PAYMENT_MAX_WEBHOOK_BODY_BYTES` | Backend | `65536` | Maximum accepted webhook request-body size in bytes (`413` before signature/JSON parsing) |
| `VITE_API_BASE_URL` | Frontend | `http://localhost:8080/api/v1` | Public backend API base URL (non-secret) |
| `VITE_APP_TITLE` | Frontend | `Routevya — Intercity Bus Travel` | Public UI title |
| `MYSQL_DATABASE` | Docker | `bus_booking_db` | Used only by optional `docker-compose.yml` |
| `MYSQL_ROOT_PASSWORD` | Docker | *(empty)* | Used only by optional `docker-compose.yml` |
| `MYSQL_PORT` | Docker | `3306` | Exposed port for optional local container |

Future AI/Otari variables are intentionally commented out in `.env.example` until Phase 6.
