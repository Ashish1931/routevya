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
| Phase 1 | Foundation (monorepo, Spring Boot, React/Vite, MySQL/Flyway config, `/api/v1/health`, Routevya branding, docs, Git/GitHub) | **Completed (local DB password entry pending)** |
| Phase 2 | Brand identity, design system, responsive frontend pages | Pending |
| Phase 3 | Full relational schema, Flyway migrations, business REST APIs, validation, locking | Pending |
| Phase 4 | Centralized sample seed data & full-stack end-to-end integration | Pending |
| Phase 5 | Open Agentic Web (`agent-manifest.json`, `.network.json`, grounded tools, runtime) | Pending |
| Phase 6 | Optional Otari integration, Neuro SAN exploration, public HTTPS deployment | Pending |
