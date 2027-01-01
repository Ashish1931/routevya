# Routevya — Frontend Design System & Homepage

## Phase 2 Status (Implemented)

Phase 2 delivers the reusable **Routevya** visual design system, bespoke local editorial photography, and the responsive **Homepage** (`/`), while preserving the Phase 1 system health diagnostic at `/status`.

## Dependency Stack (Verified Stable)

| Package | Lockfile Installed (`package-lock.json`) | `package.json` Range | Notes |
| --- | --- | --- | --- |
| `react` / `react-dom` | `19.3.1` | `^19.1.0` | Latest installed stable |
| `vite` | `8.4.5` | `^8.4.5` | Upgraded from `6.4.6` (Node `>=22.12.0`; CI uses Node 24) |
| `@vitejs/plugin-react` | `6.3.1` | `^6.3.1` | Paired with Vite 8 |
| `typescript` | `7.1.2` | `^7.1.2` | Verified with `tsc --noEmit`, `tsc -b`, and Vite 8 |
| `tailwindcss` / `@tailwindcss/vite` | `4.3.5` | `^4.1.0` | Peer range includes Vite 8 |
| `react-router-dom` | `7.18.8` | `^7.6.0` | Retained `react-router-dom` v7 |
| `lucide-react` | `1.94.0` | `^1.94.0` | MIT License UI icons |

`package-lock.json` root name is synchronized to `routevya-web`.

## Design Tokens (`src/styles/tokens.css`)

- **Primary (Deep Expressway Teal):** `#0F4C5C` (`brand-600`), hover `#0B3A47` (`brand-700`), deep `#07222B` (`brand-900`), soft tint `#EEF7F8` (`brand-50`)
- **Accent (Horizon Amber):** `#D97706` (`accent-500`), `#F59E0B` (`accent-400`), soft `#FFFBEB` (`accent-50`)
- **Neutrals:** Canvas `#F7FAF9`, Surface `#FFFFFF`, Hairline `#DFE7E6`, Primary Ink `#0F1F24`, Secondary Ink `#42565C`, Muted `#64777D`
- **Typography:** `Plus Jakarta Sans` (display headings) + `Inter` (body/UI) loaded via Google Fonts with `system-ui` fallback
- **Radii & Elevation:** `rounded-2xl` cards/search panel, `rounded-xl` buttons/inputs, subtle layered shadow tokens (`--shadow-card`, `--shadow-search`)
- **Accessibility & Motion:** Semantic landmarks, accessible form labels and `role="alert"` errors, visible focus rings, `prefers-reduced-motion: reduce` support

## Brand Mark & Third-Party Assets

- **Logo (`BrandLogo.tsx`):** Custom inline SVG curved-route mark + `Routevya` display wordmark (original work under repository MIT License).
- **Icons:** `lucide-react` `1.94.0` (MIT License).
- **Fonts:** Google Fonts — `Inter` and `Plus Jakarta Sans` (SIL Open Font License 1.1).
- **Editorial Photography (`frontend/src/assets/`):** Locally bundled, generated specifically for Routevya (no hotlinks, no watermarks, no third-party brand logos or operator partnerships):
  - `hero-expressway.jpg`
  - `route-pune-mumbai.jpg`
  - `route-mumbai-pune.jpg`
  - `route-pune-goa.jpg`
  - `route-pune-bengaluru.jpg`

## Component Organization

```text
frontend/src/
  assets/               # Locally bundled hero & route photos
  styles/tokens.css     # Tailwind v4 @theme design tokens
  constants/            # Sample routes, cities, nav items, steps, benefits
  types/                # Shared TypeScript contracts
  components/
    common/             # BrandLogo, Button, Container, SectionHeading, StatusBadge
    layout/             # SiteLayout
    navigation/         # Navbar (responsive drawer >= lg breakpoint), Footer
    forms/              # BusSearchForm (validation, swap, honest Phase 2 preview)
    cards/              # RouteCard (explicit "Sample route" badge)
  sections/             # Hero, PopularRoutes, WhyRoutevya, HowItWorks, AgenticWeb
  pages/                # HomePage (/), FoundationStatusPage (/status), NotFoundPage (*)
  services/             # apiClient, healthService
```

## Implemented vs Planned *(Reconciled Post-Phase-3H)*

- **Implemented in Frontend (Phase 2):** Responsive homepage (`/`), Routevya brand identity, sample route cards, `BusSearchForm` validation & city swap, honest Phase 2 search preview notice (no live search navigation yet), Open Agentic Web roadmap section, `/status` live health diagnostic page (connected to `GET /api/v1/health`), and branded 404 page.
- **Implemented in Backend — NOT Yet Connected to Frontend (Phases 3B–3H):**
  - `GET /api/v1/cities`, `GET /api/v1/routes`, `GET /api/v1/buses/search`, `GET /api/v1/buses/{id}`
  - `GET /api/v1/schedules/{scheduleId}/seats`
  - `POST /api/v1/bookings/drafts` & `GET /api/v1/bookings/current` (`X-Booking-Token`, 15-minute hold)
  - `POST /api/v1/bookings/current/payments` & `GET /api/v1/bookings/current/payments` (simulated payment only, `SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED.`)
  - `POST /api/v1/payments/webhooks/{provider}` (backend-to-backend HMAC-signed webhook; secret must **never** enter frontend bundles)
- **Planned (Phase 4 — Full-Stack Booking & Simulated Checkout UI, not implemented):** Typed API clients, live search results page (`/search`) with filters/sort/pagination, interactive LOWER/UPPER seat map (`/schedules/:scheduleId/seats`) with passenger form, draft summary & 15-minute hold countdown (`/booking/current`), simulated payment initiation/status polling (keeping `X-Booking-Token` strictly in memory or `sessionStorage`, never URLs or `localStorage`), and transparent `SAMPLE` / `SIMULATED PAYMENT` labels.
  - **Planned Simulated Checkout Controls *(not implemented)*:** Clearly labelled demo-outcome controls — **Simulate Success (`CAPTURED`)**, **Simulate Failure (`FAILED`)**, **Simulate Pending (`PENDING`)**, and optionally **Simulate Cancellation (`CANCELLED`)** — always displaying **`SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED.`** These controls never represent a real UPI, card, banking, or gateway transaction. They will submit only the selected outcome and `X-Booking-Token` to a dedicated opt-in non-production backend demo-payment trigger endpoint; the backend constructs and signs the simulated event with its private `PAYMENT_WEBHOOK_SECRET` and routes it internally through `PaymentWebhookService.handleWebhook(...)`, after which the frontend polls `GET /api/v1/bookings/current/payments` for authoritative status. The browser **never** accesses `PAYMENT_WEBHOOK_SECRET`, signs webhooks, or sets payment/booking status directly. See [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md#20-implementation-milestones-updated-post-phase-3h) and [SECURITY.md](SECURITY.md).
- **Planned (Phase 5 — Open Agentic Web):** Public `agent-manifest.json`, portable HOCON → `routevya.network.json`, discovery descriptors (`links.json`, `agent-mcp.json`, `.well-known/`), grounded `website_*` / WebMCP tools wrapping the backend APIs, BYOK browser runtime compatibility, and explicit user confirmation before consequential write actions.
