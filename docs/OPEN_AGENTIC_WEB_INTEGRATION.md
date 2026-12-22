# Open Agentic Web Integration (Planned — Phase 5)

Based on the official `cognizant-ai-labs/agentic-web` **Worldwide Agentic Web (WWAW) MVP Specification (Profile 0.3)** and `skills/agentify-website`.

## Key Compliance Principle

Traditional Spring Boot REST endpoints **alone** do not satisfy the Open Agentic Web specification. The specification requires a **data-only, browser-executed agent layer** published over HTTPS with CORS.

## Planned Architecture Mapping

| Specification Requirement | Planned Implementation | Status |
| --- | --- | --- |
| Public manifest (`agent-manifest.json`) | Static file generated into frontend `public/` declaring entry-point `front_man` and peers | Pending (Phase 5) |
| Portable HOCON → JSON network definition | Author `routevya.hocon`, compile via `build_network.mjs` into `routevya.network.json` | Pending (Phase 5) |
| Discovery descriptors (`links.json`, `agent-mcp.json`, `.well-known/`) | Generated alongside manifest over HTTPS | Pending (Phase 5) |
| Grounded website capabilities (`website_*` / WebMCP tools) | Typed client wrappers invoking the backend REST APIs | Pending (Phase 5) |
| User-controlled inference (BYOK) | Browser runtime accepts visitor-supplied router/keys; no shared secret in frontend | Pending (Phase 5) |
| Explicit user confirmation for write actions | Required before creating/finalizing bookings | Pending (Phase 5) |
| Cross-origin collaboration | CORS headers + user-approved peer network loading | Pending (Phase 5) |
