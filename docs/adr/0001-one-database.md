# ADR 1. One PostgreSQL for vectors, words and permissions

**Status:** proposed

## Context

Each search needs vector distance, full-text ranking and a permission check. These can live in one database, or in a vector store and a search engine beside the main database.

## Decision

Use PostgreSQL with pgvector for all three.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| Dedicated vector database | Built for very large collections | Permissions must be copied into it and kept in step |
| Elasticsearch or OpenSearch | Strong word search with BM25, also has vectors | A second system to run, and the same copied permissions |
| **PostgreSQL with pgvector** | One transaction, one permission rule, one backup | Word ranking is weaker, and scaling has a lower ceiling |

## Consequences

- A removed permission takes effect on the next query. There is no copy to go stale.
- PostgreSQL full-text ranking is not BM25. The evaluation will show if that matters.
- Look at this again if the collection passes a few million passages, or if tuning cannot reach the speed target.
