# Development Guide

## Before work
1. Read AI_CONTEXT.md.
2. Read relevant Product Specification and Architecture sections.
3. Check Roadmap and Decision Log.
4. Inspect actual code, tests, issues, and CI; docs describe intent, not implementation state.
5. Identify the milestone and acceptance criteria your task serves.

## Workflow
1. State problem and expected behavior.
2. Check whether task changes product scope or accepted architecture.
3. If it does, propose and record a decision before silently changing direction.
4. Make the smallest complete change.
5. Add tests for normal behavior, failure, and safety cases.
6. Run build, tests, format/lint, and available static/security checks.
7. Update docs and roadmap only for verified outcomes.
8. Report changed files, exact checks/results, limitations, and remaining work.

## Quality bar
- Typed contracts and validated schemas.
- Deterministic policy and recovery.
- Explicit outcomes; timeout is not proof of failure.
- Idempotency for actions and recovery.
- Preconditions and conflict detection before restoration.
- Least privilege and secret redaction.
- Structured logs and correlation IDs.
- Tests do not use real production accounts or destructive actions.
- Connector tests use mocks/sandbox; live tests are opt-in.
- No success claims without executed checks.

## Branch and commit conventions
Use feature branches for substantial changes; do not bypass branch protection or required checks. Keep commits focused. PRs include intent, scope, tests, risk, docs impact, and recovery notes. Merge after review and required checks unless repository owner explicitly directs otherwise. Never commit secrets, production snapshots, or customer data.

## Definition of done
Acceptance criteria satisfied; tests added and relevant checks pass; no known critical issue introduced; docs/roadmap reflect reality; CI status reported; feature not labeled complete when only scaffolded or mocked.