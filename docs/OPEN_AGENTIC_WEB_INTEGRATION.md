# Open Agentic Web Integration (Planned — Phase 5, Not Implemented)

Based on the official `cognizant-ai-labs/agentic-web` **Worldwide Agentic Web (WWAW) MVP Specification** and `skills/agentify-website/SKILL.md`.

## Key Compliance Principle

Traditional Spring Boot REST endpoints **alone** do not satisfy the Open Agentic Web specification. The specification requires a **data-only, browser-executed agent layer** published over HTTPS with CORS. **No Phase 5 Open Agentic Web runtime or published agent network exists yet.**

## MVP Required Artifacts & Behaviors *(Pending — Phase 5)*

| MVP Requirement | Planned Implementation | Status |
| --- | --- | --- |
| Public `agent-manifest.json` | Static manifest served from frontend `public/` declaring site agent networks and front entry-point agent | Pending (Phase 5) |
| Public resolved agent-network JSON | Author portable `routevya.hocon` and compile via `build_network.mjs` (validated with `--check`) into public `routevya.network.json` | Pending (Phase 5) |
| `links.json` peer-link metadata | Static peer-link descriptor mapping named external agent-site references and origins | Pending (Phase 5) |
| Compatible browser-executed runtime | Embed unchanged `runtime/` assets compatible with the WWAW MVP specification | Pending (Phase 5) |
| User interaction interface | Accessible chat/control UI embedded in the web app for agent interactions | Pending (Phase 5) |
| Public HTTPS & CORS behavior | Serve static manifests, network JSON, and descriptors over HTTPS with required CORS headers | Pending (Phase 5) |
| Explicit user consent for third-party sites | Prompt visitor approval before contacting or delegating to external peer agent sites | Pending (Phase 5) |
| Argument validation & approval for writes | Validate tool inputs and require explicit human approval before consequential write operations (e.g., draft creation, payment initiation) | Pending (Phase 5) |
| Private-context & credential isolation | Keep `X-Booking-Token`, payment credentials, and `PAYMENT_WEBHOOK_SECRET` out of manifests, network JSON, URLs, and agent prompts/context | Pending (Phase 5) |

## Optional / Conditional Capabilities *(Pending — Phase 5)*

| Capability | Classification | Notes |
| --- | --- | --- |
| `.well-known/` discovery metadata | Optional / conditional | Convenience standard-path discovery pointers alongside `agent-manifest.json` |
| Coded-tool bundles | Optional / conditional | Custom tool implementations beyond declarative/grounded `website_*` website capability bridges |
| Additional descriptors (e.g., `agent-mcp.json`) | Optional / conditional | MCP binding metadata where supported/needed by the chosen client or runtime |
| BYOK (Bring Your Own Key) controls | Conditional | Required where visitor-supplied LLM router/keys are used so the site host embeds zero shared secret keys |
| Cross-origin peer collaboration (`allowed_peers`) | Optional | Enable only for explicitly approved partner agent sites with visitor consent |
