# ADR 2. Permissions are enforced by row-level security

**Status:** accepted, built in phase 1

## Context

A RAG system has many places that read passages: two searches, page views, history, evaluation. One forgotten filter is a leak, and the model may repeat the leaked text in fluent prose.

## Decision

PostgreSQL row-level security decides which rows exist for a reader. The API connects with a role that cannot bypass it, and sets the reader inside each transaction.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| Filter in each query | Simple, easy to read | Relies on never forgetting |
| Filter results after the search | Easy to add | Too few results, and ranks are shaped by hidden rows |
| **Row-level security** | One rule for every query | Harder to debug, some cost per query |

## Consequences

- Tests need a real PostgreSQL.
- A missing setting returns nothing, so mistakes show up as empty results and not as leaks.
- An approximate vector index is filtered after its scan, so it needs iterative scans to return enough rows.
- The policy's cost is part of the phase 6 load test. If it is too high, the reader's document ids are worked out once per transaction.
