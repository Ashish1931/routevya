# Required User Inputs

Tracks placeholders, credentials, and decisions that require user action.

| Item | Why Needed | Phase | Mandatory? | How to Provide |
| --- | --- | --- | --- | --- |
| Final public brand name (e.g., `Routevya`) | Rename internal identifiers, UI, docs, and create public GitHub repo `Ashish1931/<name>` | End of Phase 1 / before Phase 2 | Yes | Confirm your preferred option from [BRANDING_CANDIDATES.md](BRANDING_CANDIDATES.md) |
| Local MySQL `DB_PASSWORD` | Connect Spring Boot & Flyway to local `bus_booking_db` | Phase 1 (local runtime) | Yes | Copy `.env.example` to `.env` locally and enter your MySQL root password (**never paste in chat**) |
| GitHub CLI authentication | Allow creating/pushing public GitHub repository | End of Phase 1 | Yes (for auto-push) | Run `C:\Program Files\GitHub CLI\gh.exe auth login` in your own terminal |
| Real business data / operators / routes | Replace clearly labeled sample demonstration data | Optional / post-hackathon | No | Provide curated data when ready |
| Otari credit confirmation & model budget | Enable low-cost optional LLM integration | Phase 6 | No (BYOK works without site key) | Confirm in chat before any paid call |
| Hosting provider & domain choice | Public HTTPS hackathon deployment | Phase 6 | Yes (for submission) | Choose from free/low-cost options after Phase 5 |
