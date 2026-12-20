# Security Notes

## Phase 1 Baseline Practices

- **No hardcoded credentials:** Database credentials are read from environment variables or a local Git-ignored `.env` file.
- **Safe health endpoint:** `/api/v1/health` returns only `UP`/`DOWN` status and database product name; SQL exceptions are logged with `SQLState` only and never returned to clients.
- **Centralized error handler:** `GlobalExceptionHandler` masks internal exceptions behind generic messages.
- **Explicit CORS:** Only configured origins (`CORS_ALLOWED_ORIGINS`) are permitted for `/api/**`.
- **Frontend secret boundary:** Only non-secret `VITE_*` variables are exposed to client code.

## Production Considerations (Phase 6)

- Replace `useSSL=false` with verified TLS in production JDBC URLs.
- Use a least-privilege database user rather than `root`.
- Serve frontend and backend over HTTPS.
- Add rate limiting, audit logging, and confirmation gates before consequential booking operations.
