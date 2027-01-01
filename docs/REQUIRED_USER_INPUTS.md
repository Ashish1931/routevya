# Required User Inputs

Tracks placeholders, credentials, and decisions that require user action.

| Item | Status | Why Needed | Phase | Mandatory? | How to Provide |
| --- | --- | --- | --- | --- | --- |
| Final public brand name | **Done (`Routevya`)** | Public identity & GitHub repo name | Phase 1 | Yes | Confirmed 2026-12-22 |
| GitHub CLI authentication | **Done (`Ashish1931`)** | Create & push public `Ashish1931/routevya` repo | Phase 1 | Yes | Verified via `gh auth status` |
| Local MySQL (`routevya_app` + `routevya_migrator`) setup & verification | **Done (verified locally)** | Both accounts authenticated, Flyway `V1` applied, Spring Boot connected, `/api/v1/health` returned `UP` / `MySQL` | End of Phase 2 | Yes | Verified 2026-12-23 |
| Phase 3 technical design review | **Done (Phases 3A–3H merged)** | Booking schema, APIs, security hardening, ADR, business decisions, and simulated payment all merged into `development` (`9e756cd`) | Phases 3A–3H | Yes | Completed via PRs #2–#10 |
| Demo payment trigger UX for Phase 4 | **Pending owner choice** | Decide how demo users trigger simulated webhook capture/failure without exposing `PAYMENT_WEBHOOK_SECRET` to the browser | Phase 4 | Yes (for UI demo) | Choose non-`prod` backend demo action vs CLI script |
| Real business data / operators / routes | Pending (optional) | Replace clearly labeled sample demonstration data | Post-hackathon | No | Provide curated data when ready |
| Otari credit confirmation & model budget | Pending | Enable low-cost optional LLM integration | Phase 6 | No (BYOK works without site key) | Confirm in chat before any paid call |
| Hosting provider & domain choice | Pending | Public HTTPS hackathon deployment | Phase 6 | Yes (for submission) | Choose from free/low-cost options after Phase 5 |
