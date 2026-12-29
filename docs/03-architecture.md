# 3. Architecture

## Context

```mermaid
flowchart TB
  reader(["<b>Reader</b><br/>asks and checks sources"])
  owner(["<b>Document owner</b><br/>uploads and grants access"])
  dev(["<b>Engineer</b><br/>changes code and prompts"])
  sys["<b>Cited RAG</b><br/>answers from documents,<br/>with a source for every claim"]
  idp["<b>Identity provider</b><br/>sign-in and groups"]
  llm["<b>Claude API</b><br/>writes the answer"]
  ci["<b>GitHub Actions</b><br/>runs the quality gate"]

  reader --> sys
  owner --> sys
  dev --> ci
  ci -- tests --> sys
  sys -- OpenID Connect --> idp
  sys -- question and kept passages only --> llm

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef ext fill:#fff,stroke:#64182a,color:#1d1316,stroke-dasharray:5 4
  classDef person fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class sys core
  class idp,llm,ci ext
  class reader,owner,dev person
```

Only the passages kept for a question leave the system. Whole documents never do.

## Containers

```mermaid
flowchart LR
  subgraph browser[Browser]
    web["<b>Web app</b><br/>React, TypeScript"]
  end
  subgraph server[Server]
    api["<b>API</b><br/>Spring Boot, Spring AI<br/>one deployable, six modules"]
    models["<b>Local models</b><br/>ONNX, in the same process<br/>embeddings, re-ranker"]
  end
  subgraph data[Data]
    pg[("<b>PostgreSQL</b><br/>pgvector, full-text search,<br/>row-level security")]
    files[("<b>File store</b><br/>original documents,<br/>S3-compatible")]
  end
  llm["<b>Claude API</b>"]
  otel["<b>Telemetry</b><br/>OpenTelemetry collector"]

  web -- "HTTPS, JSON" --> api
  api -- "server-sent events" --> web
  api --- models
  api -- SQL as a restricted role --> pg
  api --> files
  api -- HTTPS --> llm
  api -.-> otel

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef store fill:#fff,stroke:#64182a,color:#1d1316
  classDef ext fill:#fff,stroke:#64182a,color:#1d1316,stroke-dasharray:5 4
  class web,api,models core
  class pg,files store
  class llm,otel ext
```

## Modules inside the API

One application, split into modules with checked boundaries (Spring Modulith). A module may use another only along an arrow.

```mermaid
flowchart TB
  http["<b>web</b><br/>REST, event stream, errors"]
  answer["<b>answer</b><br/>evidence gate, prompt,<br/>citation check"]
  retrieval["<b>retrieval</b><br/>meaning, words,<br/>merge, re-rank"]
  ingest["<b>ingestion</b><br/>parse, split, embed"]
  access["<b>access</b><br/>who is asking,<br/>database session"]
  eval["<b>evaluation</b><br/>questions, metrics, gate"]

  http --> answer
  http --> ingest
  http --> access
  answer --> retrieval
  retrieval --> access
  ingest --> access
  eval --> answer
  eval --> retrieval

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class http,answer,retrieval,ingest core
  class access,eval mark
```

| Module | Public interface | Hides |
| --- | --- | --- |
| `access` | `ReaderContext`, `withReader(work)` | How the reader reaches the database session |
| `ingestion` | `submit(file, grants)`, job status | Parsers, splitting rules, embedding batches |
| `retrieval` | `retrieve(question)` returning a `Trace` | SQL, fusion, re-ranker |
| `answer` | `ask(question)` returning a stream of events | Prompt, model, citation mapping |
| `evaluation` | `run(set)`, `gate(result)` | Metrics, reports |
| `web` | HTTP | Nothing depends on it |

## One question, end to end

```mermaid
sequenceDiagram
  autonumber
  actor R as Reader
  participant W as Web app
  participant A as API
  participant D as PostgreSQL
  participant M as Local models
  participant C as Claude API

  R->>W: Ask a question
  W->>A: POST /api/questions
  A->>A: Verify token, resolve reader
  A->>M: Embed the question
  M-->>A: Vector
  A->>D: Begin, set reader for this transaction
  par by meaning
    A->>D: Nearest passages
  and by words
    A->>D: Full-text matches
  end
  D-->>A: Rows this reader may see
  A-->>W: events: scope, meaning, words
  A->>A: Merge by reciprocal rank
  A->>M: Re-rank
  A-->>W: events: merged, reranked
  alt evidence is too weak
    A-->>W: event: refusal
  else enough evidence
    A->>C: Question and kept passages, citations on
    loop for each block of the answer
      C-->>A: Text with citations
      A->>A: Map each citation to a passage id
      A-->>W: event: claim
    end
  end
  A-->>W: event: done
  W->>R: Draw the stroke to the source
```

The two searches are drawn side by side because neither needs the other. They share one transaction, and therefore one connection, so the reader setting covers both. In practice that is one SQL statement with two common table expressions.

## Technology

| Area | Choice | Why |
| --- | --- | --- |
| Backend | Java 25, Spring Boot 4.2, Spring AI 2.1 | The stack this project is meant to show. Spring AI 2.1 [is built on Boot 4.2](https://spring.io/blog/2026/11/20/spring-ai-2-1-0-GA-available-now/) |
| Database | PostgreSQL with pgvector 0.8 or later | Vectors, words and permissions in one transaction. See [ADR 1](adr/0001-one-database.md) |
| Embeddings | `multilingual-e5-small`, ONNX, 384 dimensions | Runs locally, so documents are not sent out to be indexed. Leaves room for documents in other languages |
| Re-ranker | Decided by test in phase 3 | See [ADR 4](adr/0004-reranker-by-measurement.md) |
| Answers | Claude, with citations turned on | The API returns [valid pointers to the given documents](https://platform.claude.com/docs/en/build-with-claude/citations). See [ADR 3](adr/0003-api-citations.md) |
| Frontend | React, TypeScript, Vite | Already in use in the prototype |
| Contract | OpenAPI 3.1 | [Draft](api/openapi.yaml), used to generate the web client's types |
| Tests | JUnit, Testcontainers, Vitest, Playwright | Permission rules need a real PostgreSQL, not a mock |

Versions were the latest stable ones on 29 December 2026 and should be checked again when phase 1 starts.

**What Spring AI does not cover.** Its documentation lists [one document joiner, which concatenates](https://docs.spring.io/spring-ai/reference/rag/modules.html), and no keyword or hybrid retriever. So this project writes its own `DocumentRetriever` in SQL and its own fusion step, behind Spring AI's interfaces.

## Deployment

```mermaid
flowchart LR
  subgraph local["Laptop: docker compose up"]
    l1[Web] --> l2[API] --> l3[(PostgreSQL)]
    l2 --> l4[(MinIO)]
  end
  subgraph demo[Public demo]
    d1["Static web app"] --> d2["API<br/>one container"] --> d3[("Managed<br/>PostgreSQL")]
    d2 --> d4[(Object store)]
    d2 --> d5["Claude API<br/>with a daily spending cap"]
  end
  main([main branch]) -- "gate passes" --> image[Signed image] --> demo

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class l1,l2,d1,d2 core
  class main,image mark
```

The public demo holds only the invented documents, limits questions per visitor and stops calling the model at the daily cap. After that it quotes the best passage instead.

## When something fails

| Failure | Behaviour |
| --- | --- |
| Claude API slow or down | Time out, then send the best passages as quotes and say why |
| Model cites nothing | Treated as a refusal, never shown as an answer |
| Local re-ranker fails | Continue with the merged order and record it in the trace |
| Database down | Error with a retry. No cached answers, because a cache could outlive a permission |
| Reader closes the page | The stream is cancelled and so is the model call |
