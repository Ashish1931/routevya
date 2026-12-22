# Required User Inputs

Tracks placeholders, credentials, and decisions that require user action.

| Item | Status | Why Needed | Phase | Mandatory? | How to Provide |
| --- | --- | --- | --- | --- | --- |
| Final public brand name | **Done (`Routevya`)** | Public identity & GitHub repo name | Phase 1 | Yes | Confirmed 2026-12-22 |
| GitHub CLI authentication | **Done (`Ashish1931`)** | Create & push public `Ashish1931/routevya` repo | Phase 1 | Yes | Verified via `gh auth status` |
| Local MySQL `DB_PASSWORD` | **Pending** | Connect Spring Boot & Flyway to local `bus_booking_db` | Phase 1 (local runtime) | Yes | Copy `.env.example` to `.env` locally and enter your MySQL root password (**never paste in chat**) |
| Real business data / operators / routes | Pending (optional) | Replace clearly labeled sample demonstration data | Post-hackathon | No | Provide curated data when ready |
| Otari credit confirmation & model budget | Pending | Enable low-cost optional LLM integration | Phase 6 | No (BYOK works without site key) | Confirm in chat before any paid call |
| Hosting provider & domain choice | Pending | Public HTTPS hackathon deployment | Phase 6 | Yes (for submission) | Choose from free/low-cost options after Phase 5 |
