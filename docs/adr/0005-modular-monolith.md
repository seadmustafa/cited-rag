# ADR 5. One application with modules, not microservices

**Status:** accepted, built in phase 1

## Context

The pipeline has clear stages that could be separate services. The project has one maintainer and one database.

## Decision

Build one Spring Boot application, with module boundaries checked by a test.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| A service per stage | Stages scale separately | Network calls inside one question, several deployments, the reader's identity passed between services |
| **One application, checked modules** | One transaction for permissions and search, simple to run | Heavy ingestion can compete with questions |

## Consequences

- `docker compose up` stays small enough for a visitor to try.
- Ingestion runs as background jobs with a limited number of workers. If it slows questions down, the same image can run a second time as a worker.
- The author's [polyglot-bank](https://github.com/seadmustafa/polyglot-bank) already shows microservices. This project shows when not to use them.
