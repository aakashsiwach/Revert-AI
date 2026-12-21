# Decision Log

Record decisions affecting product scope, contracts, architecture, security, or roadmap. New entries go at the bottom. Proposals are not accepted until status says Accepted.

## D-0001 — Recovery safety, not universal undo
- Status: Accepted baseline
- Decision: Distinguish exact reversibility, compensation, irreversible effects, and unknown semantics.
- Rationale: External systems do not share a transaction boundary; compensation is not equivalent to restoring original state.
- Consequence: APIs, UI, logs, and docs must use precise recovery language.

## D-0002 — Java/Spring Boot first-class developer experience
- Status: Accepted baseline
- Decision: First SDK/starter and example target Java and Spring Boot.
- Rationale: Focus initial audience and integration experience.
- Consequence: Core should be modular, but first release need not support all languages.

## D-0003 — Open-source core before hosted product
- Status: Accepted baseline
- Decision: Validate a useful open-source core before committing to SaaS scope or pricing.
- Rationale: Build trust and test integration demand/willingness to pay.
- Consequence: Dashboard, enterprise controls, and pricing remain hypotheses.

## D-0004 — Narrow vertical slice before connector breadth
- Status: Proposed; needs validation
- Proposal: Start with one GitHub mutation and one PostgreSQL demo mutation.
- Rationale: Prove complete lifecycle before many shallow integrations.
- Open question: Which exact GitHub operation and database mutation should anchor the first slice?
 
## D-0005 — Recovery idempotency is scoped to action receipt
- Status: Accepted
- Decision: Accept an optional recovery `Idempotency-Key` header and persist its outcome per action receipt. Reusing a key returns the stored attempt outcome without invoking the connector again; an intentional retry after failure must use a new key and pass fresh safety/conflict checks.
- Rationale: A lost HTTP response must not cause the same recovery handler to mutate a provider twice, while a new key clearly signals an operator-approved retry.
- Consequence: Recovery outcomes, attempt history, and key outcome are written atomically in PostgreSQL. Keys are owner-scoped via the action receipt and limited to 1-128 safe characters.
