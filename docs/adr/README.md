# Architecture decisions

Each record says what was decided, what else was considered and what it costs.

| ADR | Decision | Status |
| --- | --- | --- |
| [1](0001-one-database.md) | One PostgreSQL for vectors, words and permissions | Proposed |
| [2](0002-row-level-security.md) | Permissions are enforced by row-level security | Proposed |
| [3](0003-api-citations.md) | Citations come from the Claude API, not from the prompt | Proposed |
| [4](0004-reranker-by-measurement.md) | The re-ranker is chosen by measurement | Open until phase 3 |
| [5](0005-modular-monolith.md) | One application with modules, not microservices | Proposed |
| [6](0006-one-search-first.md) | One search per question, no agent at first | Proposed |
