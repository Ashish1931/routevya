# Routevya — Project Overview

**Tagline:** *Every intercity route, made effortless.*

**Repository:** [https://github.com/Ashish1931/routevya](https://github.com/Ashish1931/routevya)

## Purpose

An independent, Open Agentic Web-compatible intercity bus booking platform built for the **Open Agentic Web Challenge** and long-term portfolio use.

The platform lets human travelers discover routes, compare buses, inspect schedules and seat availability, and prepare booking drafts—and in a later phase will allow AI agents to discover and invoke those same capabilities safely through the Open Agentic Web (WWAW) standard.

## Brand Identity

**Routevya** was selected as the final public brand name after researching alternatives to the retired working name (`travena.ae` overlap). See [BRANDING_CANDIDATES.md](BRANDING_CANDIDATES.md) and [ADR-002](DECISIONS/ADR-002-brand-selection-routevya.md). Internal Java package `com.busbooking` and local database `bus_booking_db` remain stable to avoid unnecessary refactoring of working code.

## Current Status

| Phase | Scope | Status |
| --- | --- | --- |
| Phase 1 | Foundation (monorepo, Spring Boot `4.2.1`, React/Vite, MySQL 8.4/Flyway `V1`, `/api/v1/health`, Routevya branding, docs, Git/GitHub) | **Completed** |
| Phase 2 | Brand identity, design system, responsive homepage (`/`), `/status` diagnostic page, CI, MySQL least-privilege hardening | **Completed** |
| Phases 3A–3H | Full backend core: `V2` booking schema (3A), discovery/search APIs (3B), seat map & dev sample refresh (3C), draft creation & 15m holds (3D), `X-Booking-Token` retrieval (3E), `prod` logging/rate limits/expiry sweep (3F), payment ADR & business decisions (3G), simulated payment & authoritative booking confirmation (`V3`, HMAC webhooks, late-capture `REFUND_PENDING`, SpringDoc disabled in `prod`) (3H) | **Completed** (`development` at `9e756cd`) |
| Phase 4 | Full-stack frontend booking & simulated checkout integration (search results, seat map, draft form, countdown, simulated payment flow) | **Pending** |
| Phase 5 | Open Agentic Web (`agent-manifest.json`, `.network.json`, grounded `website_*` / WebMCP tools, BYOK browser runtime) | **Pending** |
| Final Deployment & Submission | Public HTTPS deployment, environment hardening, end-to-end demo & hackathon submission preparation (real payment gateway/accounts/refund execution remain post-hackathon deferred) | **Pending** |
