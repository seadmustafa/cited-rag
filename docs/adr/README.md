# Architecture decisions

Each record says what was decided, what else was considered and what it costs.

| ADR | Decision | Status |
| --- | --- | --- |
| [1](0001-one-database.md) | One PostgreSQL for vectors, words and permissions | Proposed |
| [2](0002-row-level-security.md) | Permissions are enforced by row-level security | Proposed |
| [3](0003-api-citations.md) | Citations come from the Claude API, not from the prompt | Proposed |
| [4](0004-reranker-by-measurement.md) | The re-ranker is chosen by measurement | Open until phase 3 |
| [5](0005-modular-monolith.md) | One application with modules, not microservices | Proposed |
| [6](0006-bounded-research.md) | Research is a separate, bounded mode | Proposed |
| [7](0007-organisations-in-one-database.md) | Organisations share a database, separated by row-level security | Proposed |
| [8](0008-roles-are-not-groups.md) | Roles say what you can do, groups say what you can read | Proposed |
| [9](0009-keycloak-for-sign-in.md) | Keycloak signs people in, the application decides what they may do | Accepted, server part in phase 1 |
| [10](0010-follow-ups-see-questions-only.md) | A follow-up is rewritten from the reader's questions only | Proposed |
