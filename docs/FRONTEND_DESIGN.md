# Routevya — Frontend Design System & Homepage

## Phase 2 Status (Implemented)

Phase 2 delivers the reusable **Routevya** visual design system, bespoke local editorial photography, and the responsive **Homepage** (`/`), while preserving the Phase 1 system health diagnostic at `/status`.

## Dependency Stack (Verified Stable)

| Package | Previous | Selected | Notes |
| --- | --- | --- | --- |
| `react` / `react-dom` | `19.3.1` | `19.3.1` | Already latest stable |
| `vite` | `6.4.6` | **`8.4.5`** | Upgraded (Node `>=22.12.0`; installed `24.18.0`) |
| `@vitejs/plugin-react` | `4.7.0` | **`6.3.1`** | Paired with Vite 8 |
| `typescript` | `5.9.3` | **`7.1.2`** | Verified with `tsc --noEmit`, `tsc -b`, and Vite 8 |
| `tailwindcss` / `@tailwindcss/vite` | `4.3.5` | `4.3.5` | Peer range includes Vite 8 |
| `react-router-dom` | `7.18.8` | `7.18.8` | Retained (latest stable `react-router-dom`; avoids unnecessary migration to consolidated `react-router` v8 framework API) |
| `lucide-react` | — | **`1.94.0`** | Added (MIT License) for consistent UI icons |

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

## Implemented vs Planned

- **Implemented (Phase 2):** Responsive homepage, Routevya brand identity, sample route cards, search validation & city swap, honest search preview notice, Open Agentic Web roadmap section, `/status` health page, branded 404 page.
- **Planned (Phases 3–5):** Live MySQL-backed bus search results, operator/bus details, interactive seat selection, booking drafts, and Open Agentic Web manifests/tools.
