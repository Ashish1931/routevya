# Required User Inputs

Tracks placeholders, credentials, and decisions that require user action.

| Item | Status | Why Needed | Phase | Mandatory? | How to Provide |
| --- | --- | --- | --- | --- | --- |
| Final public brand name | **Done (`Routevya`)** | Public identity & GitHub repo name | Phase 1 | Yes | Confirmed 2026-12-22 |
| GitHub CLI authentication | **Done (`Ashish1931`)** | Create & push public `Ashish1931/routevya` repo | Phase 1 | Yes | Verified via `gh auth status` |
| Local MySQL (`routevya_app` + `routevya_migrator`) setup & verification | **Pending** | Configure separated DML/DDL users and verify real MySQL 8.4 + Flyway + `/api/v1/health` before Phase 3 | End of Phase 2 | Yes | Run `.\scripts\setup-local-mysql.ps1` locally, then `Set-Location .\backend; .\mvnw.cmd spring-boot:run` |
| Phase 3 technical design review | **Pending** | Approve ER diagram, APIs, booking-draft expiry, and seed profile strategy before implementation | Before Phase 3 | Yes | Review [PHASE_3_DESIGN.md](PHASE_3_DESIGN.md) |
| Real business data / operators / routes | Pending (optional) | Replace clearly labeled sample demonstration data | Post-hackathon | No | Provide curated data when ready |
| Otari credit confirmation & model budget | Pending | Enable low-cost optional LLM integration | Phase 6 | No (BYOK works without site key) | Confirm in chat before any paid call |
| Hosting provider & domain choice | Pending | Public HTTPS hackathon deployment | Phase 6 | Yes (for submission) | Choose from free/low-cost options after Phase 5 |
