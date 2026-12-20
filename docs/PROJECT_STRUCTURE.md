# Project Structure

The starter is intentionally a single Maven module with package boundaries. Split into modules only when dependency boundaries and release needs justify it.

- `core.model`: immutable action contracts, risk/reversibility enums, execution results.
- `core.spi`: action execution, policy, capture, and recovery extension points.
- `engine`: planned orchestration, state transitions, idempotency, recovery planning.
- `policy`: planned configurable policy rules and approval decisions.
- `persistence`: planned PostgreSQL records, repositories, audit trail.
- `api`: REST endpoints and DTOs; health endpoint currently scaffolded.
- `connector.github`: planned GitHub-specific mutation, verification, and compensation.
- `connector.postgres`: planned controlled database adapter and demo actions.
- `src/main/resources/db/migration`: Flyway schema migrations.
- `src/test`: unit and integration tests.

## Future module extraction
Potential modules: `revert-ai-core`, `revert-ai-spring-boot-starter`, `revert-ai-persistence-postgres`, `revert-ai-connector-github`, and `revert-ai-demo`. Keep the current project simple until real dependency boundaries emerge.

## Status
Present: application entry point, core enums/records and SPI interfaces, health endpoint, initial PostgreSQL schema, Docker/CI scaffold.
Planned: full lifecycle engine, real policy implementation, repositories, GitHub connector, recovery workflow, approval flow, and complete API.
