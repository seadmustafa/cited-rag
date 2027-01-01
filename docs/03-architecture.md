# 3. Architecture

## Context

```mermaid
flowchart TB
  reader(["<b>Reader</b><br/>asks and checks sources"])
  owner(["<b>Document owner</b><br/>uploads and grants access"])
  admin(["<b>Administrator, auditor</b><br/>people, settings, log"])
  oper(["<b>Platform operator</b><br/>organisations and limits"])
  dev(["<b>Engineer</b><br/>changes code and prompts"])
  sys["<b>Cited RAG</b><br/>answers from documents,<br/>with a source for every claim"]
  idp["<b>Keycloak</b><br/>sign-in, passwords,<br/>organisation membership"]
  llm["<b>Claude API</b><br/>writes the answer"]
  ci["<b>GitHub Actions</b><br/>runs the quality gate"]

  reader --> sys
  owner --> sys
  admin --> sys
  oper --> sys
  dev --> ci
  ci -- tests --> sys
  sys -- OpenID Connect --> idp
  sys -- question and kept passages only --> llm

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef ext fill:#fff,stroke:#64182a,color:#1d1316,stroke-dasharray:5 4
  classDef person fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class sys core
  class idp,llm,ci ext
  class reader,owner,admin,oper,dev person
```

Only the passages kept for a question leave the system. Whole documents never do.

## Containers

```mermaid
flowchart LR
  subgraph browser[Browser]
    web["<b>Web app</b><br/>React, TypeScript"]
  end
  subgraph server[Server]
    api["<b>API</b><br/>Spring Boot, Spring AI<br/>one deployable, ten modules"]
    models["<b>Local models</b><br/>ONNX, in the same process<br/>embeddings, re-ranker"]
  end
  subgraph data[Data]
    pg[("<b>PostgreSQL</b><br/>pgvector, full-text search,<br/>row-level security")]
    files[("<b>File store</b><br/>original documents,<br/>S3-compatible")]
  end
  llm["<b>Claude API</b>"]
  otel["<b>Telemetry</b><br/>OpenTelemetry collector"]
  kc["<b>Keycloak</b><br/>sign-in pages, tokens,<br/>invitations"]

  web -- "HTTPS, JSON" --> api
  api -- "server-sent events" --> web
  api --- models
  api -- SQL as a restricted role --> pg
  api --> files
  api -- HTTPS --> llm
  api -.-> otel
  web -- "sign-in, OpenID Connect" --> kc
  api -- "public keys, invitations" --> kc

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef store fill:#fff,stroke:#64182a,color:#1d1316
  classDef ext fill:#fff,stroke:#64182a,color:#1d1316,stroke-dasharray:5 4
  class web,api,models core
  class pg,files store
  class llm,otel,kc ext
```

## Modules inside the API

One application, split into modules with checked boundaries (Spring Modulith). A module may use another only along an arrow.

```mermaid
flowchart TB
  http["<b>web</b><br/>REST, event stream, errors"]
  research["<b>research</b><br/>plan, steps,<br/>step limit"]
  answer["<b>answer</b><br/>follow-ups, evidence gate,<br/>prompt, citation check"]
  retrieval["<b>retrieval</b><br/>meaning, words,<br/>merge, re-rank"]
  ingest["<b>ingestion</b><br/>parse, split, embed"]
  access["<b>access</b><br/>organisations, people,<br/>roles, groups, session"]
  models["<b>models</b><br/>embeddings,<br/>re-ranker"]
  audit["<b>audit</b><br/>append-only log"]
  usage["<b>usage</b><br/>tokens and limits"]
  eval["<b>evaluation</b><br/>questions, metrics, gate"]

  http --> research
  http --> answer
  research --> answer
  research --> retrieval
  http --> ingest
  http --> access
  http --> audit
  answer --> retrieval
  answer --> usage
  answer --> access
  answer --> audit
  retrieval --> access
  retrieval --> models
  ingest --> models
  usage --> access
  access --> audit
  ingest --> audit
  ingest --> access
  eval --> answer
  eval --> retrieval

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class http,research,answer,retrieval,ingest core
  class access,audit,usage,eval,models mark
```

| Module | Public interface | Hides |
| --- | --- | --- |
| `access` | `Actor`, `withActor(work)`, people, documents and organisations | How a person's organisation and groups reach the database session |
| `audit` | `record(kind, text, result, sources)`, `visible(…)` | Storage. There is no update or delete |
| `usage` | `reserve(model, atMost)`, `settle(reservation, used)` | Counting, prices, the month, reservations that were never settled |
| `research` | `Research`, a course for `ask(question, follows, course)` | Planner, rule for references, step limit |
| `ingestion` | `Uploads`, `Library`: submit a file, follow the job, read a page, delete | Parsers, splitting rules, embeddings, file store, worker |
| `models` | `question(text)`, `passages(texts)`, `scores(question, passages)` | Model files, tokenizer, batches |
| `retrieval` | `retrieve(question)` returning a `Trace` | SQL, fusion, re-ranker |
| `answer` | `ask(question, follows)`, then `follow(stop, listener)` | Prompts, model, citation mapping, what is stored |
| `evaluation` | `run(set, settings)`, `gate(result)` | Metrics, reports, the review queue |
| `web` | HTTP | Nothing depends on it |

## Signing in

```mermaid
sequenceDiagram
  autonumber
  actor R as Person
  participant W as Web app
  participant K as Keycloak
  participant A as API
  participant D as PostgreSQL
  R->>W: Open the app
  W->>W: Make a secret, keep it, hash it
  W->>K: Redirect with the hash (PKCE)
  K-->>R: Our theme: e-mail, then password
  R->>K: Sign in
  K-->>W: Redirect with a one-time code
  W->>K: Code and the secret
  K-->>W: Tokens, kept in memory
  W->>A: Any request, with the access token
  A->>A: Check signature, issuer, audience, expiry
  A->>D: Find the person by Keycloak's identifier
  alt active, and the organisation matches
    A->>D: Roles and groups from our own tables
    A-->>W: The answer to the request
  else new, but Keycloak puts them in one of our organisations
    A->>D: Add them to the first group, with the roles of the token, this once
    A-->>W: The answer to the request
  else suspended, mismatched or from nowhere
    A-->>W: 403, with the reason
  end
```

**The token introduces a person. The application's own record decides what they may do.** So a changed role or group applies to the next request, without waiting for a token to expire. See [ADR 9](adr/0009-keycloak-for-sign-in.md).

All steps work with `docker compose up`. The web server passes `/api` on to the API, so the browser sees one address and needs no permission for a second one. [`keycloak/ask-as.mjs`](../keycloak/ask-as.mjs) makes the same journey from a terminal.

### From invitation to first question

```mermaid
sequenceDiagram
  autonumber
  actor M as Administrator
  participant A as API
  participant K as Keycloak
  actor N as New person
  M->>A: Name, e-mail and groups
  A->>A: mayDo? Then save as invited, with a log entry
  A->>K: Invite to the organisation
  K-->>N: E-mail with a link that expires
  N->>K: Open it, choose a password
  K->>K: Address must match the invitation, then add to the organisation
  K-->>N: On to the app, which signs in
  N->>A: First request
  A->>A: Match the e-mail once, store the identifier, set to active
```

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
  opt it follows an earlier question
    A->>C: Both questions, no answers and no passages
    C-->>A: One question that stands alone
    A-->>W: event: rewritten
  end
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

## From an upload to a page

```mermaid
sequenceDiagram
  autonumber
  actor O as Owner
  participant A as API
  participant F as File store
  participant D as PostgreSQL
  participant W as Worker, same process
  O->>A: POST /api/documents
  A->>A: mayDo? Type by content, size, same file already here?
  A->>F: Original file
  A->>D: Job, with everything the document will need
  A-->>O: 202 and the job
  W->>D: Take the oldest job
  W->>F: Read the file
  W->>W: Parse, split, flag, embed. No transaction is open
  alt all of it worked
    W->>D: Document, version, pages, passages, grants and log entry, one transaction
  else it cannot be read
    W->>D: Reason in the job, file marked for removal
  end
  O->>A: GET /api/jobs/{id}
  A-->>O: ready, or failed with the reason
```

Nothing is written about a document before all of it is ready, so there is no half document to hide or clean up. If the worker stops in the middle, the job is taken again after 15 minutes. Trouble with the store or the database is tried three times. A file that cannot be read is not.

The worker signs in to the database with its own role, `app_ingest`. It sees one organisation at a time and no people.

## A research question

```mermaid
sequenceDiagram
  autonumber
  actor R as Reader
  participant A as API
  participant P as Planner
  participant S as Search and answer
  R->>A: Question, research on
  A->>P: Question only, no documents
  P-->>A: Two to four smaller questions
  A-->>R: event: steps
  loop each step, at most six
    A->>A: Set aside the cost of this step
    A->>S: One smaller question, same reader
    S-->>A: Cited claims, or nothing
    A->>A: Clause refers to another clause? Add a step
    A-->>R: events: steps, claim
  end
  A-->>R: event: done
```

The planner sees the question and no document text, so a planted instruction cannot reach it. Steps for references come from a fixed rule, not from the model.

Research adds no way around the rules. `answer` owns what holds for every answer: sources, cost, stopping and what is stored. Research only decides which questions to ask it, and in which order. If the monthly limit is reached in the middle, the steps that are left are quoted.

## How a change of access travels

```mermaid
sequenceDiagram
  autonumber
  actor M as Administrator
  participant A as API
  participant D as PostgreSQL
  actor I as Reader
  M->>A: Add Ines to Fleet office
  A->>A: mayDo? Role, same organisation, not herself
  A->>D: Membership and log entry, one transaction
  I->>A: Next question
  A->>D: Search as Ines
  D-->>A: Charter passages now included
  Note over A,D: Nothing to refresh. The policy reads the tables.
```

## Technology

| Area | Choice | Why |
| --- | --- | --- |
| Backend | Java 25, Spring Boot 4.2, Spring AI 2.1 | The stack this project is meant to show. Spring AI 2.1 [is built on Boot 4.2](https://spring.io/blog/2026/11/20/spring-ai-2-1-0-GA-available-now/) |
| Database | PostgreSQL with pgvector 0.8 or later | Vectors, words and permissions in one transaction. See [ADR 1](adr/0001-one-database.md) |
| Embeddings | `e5-small-v2`, ONNX, 384 dimensions | Runs locally, so documents are not sent out to be indexed. English only. See [ADR 12](adr/0012-local-embeddings.md) |
| File store | Versity S3 Gateway on a folder | The S3 interface in one small container. Any S3 service can replace it. See [ADR 11](adr/0011-file-store.md) |
| Reading files | PDFBox, Apache POI, commonmark | Give positions, styles and structure. No service needed |
| Re-ranker | `ms-marco-MiniLM-L6-v2`, ONNX, 8 bit | Chosen by test from four. Runs locally. See [ADR 4](adr/0004-reranker-by-measurement.md) |
| Answers | Claude Opus 5.6 through Anthropic's Java SDK, with citations turned on | The API returns [valid pointers to the given documents](https://platform.claude.com/docs/en/build-with-claude/citations). See [ADR 3](adr/0003-api-citations.md) |
| Sign-in | Keycloak 26.8, one realm with organisations | Passwords, resets, invitations and later single sign-on, without writing them. See [ADR 9](adr/0009-keycloak-for-sign-in.md) |
| Frontend | React, TypeScript, Vite | Already in use in the prototype |
| Contract | OpenAPI 3.1 | [Draft](api/openapi.yaml), used to generate the web client's types |
| Tests | JUnit, Testcontainers, Vitest, Playwright | Permission rules need a real PostgreSQL, not a mock |

Versions were the latest stable ones on 31 December 2026, when phase 1 was built: Spring Boot 4.2.1, Spring Modulith 2.2.0, PostgreSQL 18. Phase 2 added Spring AI 2.1.1, of which only the embedding interface is used. Phase 4 added Anthropic's Java SDK 3.27.0.

**What Spring AI does not cover.** It reads Claude's citations, but returns them as one list for the whole answer, without the sentence each belongs to. That link is the point of this project, so answers use [Anthropic's own SDK](adr/0003-api-citations.md). Its documentation lists [one document joiner, which concatenates](https://docs.spring.io/spring-ai/reference/rag/modules.html), and no keyword or hybrid retriever. So this project writes its own `DocumentRetriever` in SQL and its own fusion step, behind Spring AI's interfaces.

## Deployment

```mermaid
flowchart LR
  subgraph local["Laptop: docker compose up"]
    l1[Web] --> l2[API] --> l3[(PostgreSQL)]
    l2 --> l4[("File store")]
    l1 --> l5[Keycloak] --> l6["Mail catcher"]
  end
  subgraph demo[Public demo]
    d1["Static web app"] --> d2["API<br/>one container"] --> d3[("Managed<br/>PostgreSQL")]
    d2 --> d4[(Object store)]
    d1 --> d6["Keycloak<br/>own database"]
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
| Local re-ranker fails | Continue with the merged order. The trace then has no re-ranked list |
| File store down | Uploads get `503`. Reading pages continues, because passages are in the database. Deletions wait and are tried again |
| A file cannot be read | The job says why. No row and no file stays behind |
| Database down | Error with a retry. No cached answers, because a cache could outlive a permission |
| Keycloak down | People already signed in continue until their token expires, at most five minutes. Nobody new gets in |
| Rewriting a follow-up fails | Search for the reader's own words, and show that |
| Reader closes the page | The stream is cancelled and so is the model call |
