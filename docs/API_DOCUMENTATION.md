# API Documentation

Interactive OpenAPI documentation is available when the backend is running:
- OpenAPI JSON: `GET /api-docs`
- Swagger UI: `/swagger-ui.html`

## Implemented Endpoints (Phase 1)

### `GET /api/v1/health`

Checks application status and performs a live JDBC `Connection.isValid(2)` check against the configured database without exposing credentials, JDBC URLs, or internal stack traces.

**200 OK (database reachable):**
```json
{
  "status": "UP",
  "service": "Bus Booking Platform",
  "dataMode": "SAMPLE",
  "database": {
    "status": "UP",
    "product": "MySQL"
  },
  "timestamp": "2026-12-20T09:00:00Z"
}
```

**503 Service Unavailable (database unreachable):**
```json
{
  "status": "DEGRADED",
  "service": "Bus Booking Platform",
  "dataMode": "SAMPLE",
  "database": {
    "status": "DOWN",
    "product": "unavailable"
  },
  "timestamp": "2026-12-20T09:00:00Z"
}
```

## Planned Endpoints (Phase 3)

- `GET /api/v1/cities`
- `GET /api/v1/routes`
- `GET /api/v1/buses/search`
- `GET /api/v1/buses/{id}`
- `GET /api/v1/schedules/{id}/seats`
- `POST /api/v1/bookings/drafts`
- `GET /api/v1/bookings/{id}`
