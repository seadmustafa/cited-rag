# ADR 7. Organisations share a database, separated by row-level security

**Status:** accepted, built in phase 1

## Context

The first release serves several organisations from one installation. A leak between two customers is worse than any other failure in this system.

## Decision

Every table that holds customer data has an `org_id`. Row-level security compares it with the organisation of the current transaction, before any group rule. Foreign keys include `org_id`, so a grant that joins a document of one organisation to a group of another cannot be stored at all.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| Database for each organisation | Strongest separation | Migrations, connections and backups multiply. Heavy for small customers |
| Schema for each organisation | Good separation | Migrations multiply, and pooled connections must switch schema safely |
| **Shared tables with `org_id`** | One migration, one pool, cheap to add a customer | Relies on policies being right, so they need the most tests |

## Consequences

- Search statistics can leak too. If word rarity were counted across customers, one customer's documents would change another's ranking. The prototype keeps an index for each organisation. PostgreSQL's built-in ranking uses no such statistics, but a BM25 extension would, so [the pipeline](../05-rag-pipeline.md) treats that as a condition for adopting one.
- One busy organisation can slow the others. Limits are set for each organisation.
- A customer that needs its own database can have its own installation. The code does not change.
