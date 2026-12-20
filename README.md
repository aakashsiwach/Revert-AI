# Revert AI

Safety, recovery, and audit infrastructure for AI agents that take real-world actions.

Revert AI helps agent builders classify action risk and reversibility, preserve recovery evidence, verify outcomes, and coordinate safe rollback or compensation.

**Important:** Revert AI does not promise universal undo. Some actions are exactly reversible, some require compensating actions, and some are irreversible.

## Project status
This repository is in the product-definition/documentation stage. Implementation is not yet confirmed. Documents describe intended behavior, not shipped features.

## Start here
- [AI_CONTEXT.md](AI_CONTEXT.md) — portable context and mandatory rules for every coding agent.
- [Product Specification](docs/PRODUCT_SPEC.md) — users, problem, MVP, requirements, and exclusions.
- [Architecture](docs/ARCHITECTURE.md) — proposed components and system boundaries.
- [Roadmap](docs/ROADMAP.md) — milestone gates, not a day-by-day schedule.
- [Development Guide](docs/DEVELOPMENT_GUIDE.md) — workflow and definition of done.
- [Decision Log](docs/DECISIONS.md) — accepted decisions and open proposals.
- [Security Principles](docs/SECURITY.md) — safety requirements.

## Initial target
A Java/Spring Boot-native safety and recovery layer for agentic workflows. The first validation target is controlled workflows that mutate GitHub or PostgreSQL state.

## Principles
- Safety before convenience.
- Distinguish exact rollback from compensation and irreversible effects.
- Capture minimal recovery state before mutation.
- Verify outcomes instead of trusting tool responses alone.
- Use deterministic recovery handlers, not arbitrary LLM-generated scripts.
- Require human approval for high-risk actions.
- Keep action and recovery evidence auditable.
- Open-source core first; validate hosted and enterprise demand.

Use status labels: Implemented, Tested, Planned, Proposed, or Needs validation. Never describe a planned feature as shipped.

## Starter scaffold status
The initial Java 21 / Spring Boot scaffold is now present, including core action models and extension interfaces, a health endpoint, PostgreSQL/Flyway schema, Docker Compose, and GitHub Actions CI. See [Project Structure](docs/PROJECT_STRUCTURE.md) and [Architecture](docs/ARCHITECTURE.md). This is scaffolding, not a complete safety/recovery engine; orchestration, real policy, connectors, and recovery behavior remain planned.
