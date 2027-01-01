# Required User Inputs

Tracks placeholders, credentials, and decisions that require user action.

| Item | Status | Why Needed | Phase | Mandatory? | How to Provide |
| --- | --- | --- | --- | --- | --- |
| Final public brand name | **Done (`Routevya`)** | Public identity & GitHub repo name | Phase 1 | Yes | Confirmed 2026-12-22 |
| GitHub CLI authentication | **Done (`Ashish1931`)** | Create & push public `Ashish1931/routevya` repo | Phase 1 | Yes | Verified via `gh auth status` |
| Local MySQL (`routevya_app` + `routevya_migrator`) setup & verification | **Done (verified locally)** | Both accounts authenticated, Flyway `V1` applied, Spring Boot connected, `/api/v1/health` returned `UP` / `MySQL` | End of Phase 2 | Yes | Verified 2026-12-23 |
| Phase 3 technical design review | **Done (Phases 3A–3H merged)** | Booking schema, APIs, security hardening, ADR, business decisions, and simulated payment all merged into `development` (`9e756cd`) | Phases 3A–3H | Yes | Completed via PRs #2–#10 |
| Demo payment trigger UX for Phase 4 | **Selected (not yet implemented)** | **Dedicated non-prod backend demo-payment trigger** generating and signing simulated events server-side and invoking `PaymentWebhookService.handleWebhook(...)` internally (`PAYMENT_WEBHOOK_SECRET` stays backend-only; disabled in `prod`). See [PHASE_3G_PAYMENT_CONFIRMATION_ADR.md](PHASE_3G_PAYMENT_CONFIRMATION_ADR.md#20-implementation-milestones-updated-post-phase-3h) | Phase 4 | Yes (for UI demo) | Owner-selected architecture; pending Phase 4 implementation |
| Hosting provider & domain choice | Pending | Public HTTPS deployment required for January 2027 hackathon submission (no paid service without explicit owner approval) | Final Hackathon Deployment & Submission | Yes (for submission) | Choose from free/low-cost options before submission |
| Real business data / operators / routes | Pending (optional) | Replace clearly labeled sample demonstration data | Post-hackathon | No | Provide curated data when ready |
| Otari credit confirmation & model budget | Pending | Enable low-cost optional LLM integration | Post-hackathon / Optional | No (BYOK works without site key) | Confirm in chat before any paid call |
| Live payment gateway, merchant KYC & production refund setup | Deferred | Commercial provider onboarding and real-money processing | Post-hackathon (production) | No (simulated only for hackathon) | Separate explicit owner approval required |
