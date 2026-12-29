# 9. Delivery plan

## Phases

```mermaid
flowchart LR
  P0["<b>0. Design</b><br/>prototype, plan"]
  P1["<b>1. Foundation</b><br/>database, sign-in, CI"]
  P2["<b>2. Ingestion</b><br/>files to passages"]
  P3["<b>3. Retrieval</b><br/>search and quality gate"]
  P4["<b>4. Answers</b><br/>claims and refusals"]
  P5["<b>5. Interface</b><br/>prototype on real API"]
  P6["<b>6. Hardening</b><br/>security, speed, access"]
  P7["<b>7. Launch</b><br/>demo and write-up"]

  P0 --> P1 --> P2 --> P3 --> P4 --> P6 --> P7
  P2 --> P5
  P4 --> P5 --> P6

  classDef done fill:#ffe03a,stroke:#1d1316,color:#1d1316
  classDef next fill:#64182a,stroke:#64182a,color:#fff
  classDef later fill:#fff,stroke:#64182a,color:#1d1316
  class P0 done
  class P1 next
  class P2,P3,P4,P5,P6,P7 later
```

| Phase | Outcome a visitor can see | Size | Requirements |
| --- | --- | --- | --- |
| 0. Design | A clickable prototype and this plan | **Prototype and first plan ready** | |
| 1. Foundation | `docker compose up` starts an app that knows who you are | 16 | R5 |
| 2. Ingestion | Upload a PDF and see its passages on the page | 21 | R1, R11 |
| 3. Retrieval | The Quality page shows real numbers, and CI enforces them | 26 | R2, R5, R8 |
| 4. Answers | Ask by API and get cited claims or a refusal | 21 | R3, R6, R7 |
| 5. Interface | The prototype, on real documents | 21 | R4, R9, R10 |
| 6. Hardening | Security tests, load numbers, accessibility report | 18 | R7 |
| 7. Launch | A public demo, a video and an article | 13 | |

Size is in points: 1 is trivial, 2 small, 3 medium, 5 large, 8 should be split. The total is 136. There are no dates here, because no work has been timed yet. After phase 1 the pace is known and dates can be added.

**The quality gate is in phase 3, before the first generated answer.** If retrieval does not find the right passage, no prompt can fix it.

## Milestones

```mermaid
flowchart LR
  A(["<b>A. It is safe</b><br/>end of phase 1<br/>no reader sees a hidden row"])
  B(["<b>B. It finds</b><br/>end of phase 3<br/>recall gate passes on held-out questions"])
  C(["<b>C. It answers</b><br/>end of phase 4<br/>every claim has a valid source"])
  D(["<b>D. It ships</b><br/>end of phase 7<br/>public demo is live"])
  A --> B --> C --> D
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class A,B,C,D mark
```

Each milestone is a point to stop and decide. If B fails, phase 4 does not start.

## Work breakdown

### Phase 1. Foundation

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 1.1 | Repository layout, `api/` with Spring Boot, module boundary test | 2 | |
| 1.2 | Compose file: PostgreSQL with pgvector, MinIO, identity provider with three demo readers | 2 | |
| 1.3 | Database migrations for documents, passages, groups and grants | 3 | 1.2 |
| 1.4 | Row-level security and the two database roles | 3 | 1.3 |
| 1.5 | Sign-in, and the reader set for each transaction | 3 | 1.4 |
| 1.6 | CI: build, tests on real PostgreSQL, web checks | 2 | 1.1 |
| 1.7 | Permission tests for threats T1 and T2 | 1 | 1.5 |

**Done when** a test that forgets its filter still gets no hidden row, a reused connection carries no identity, and a new machine reaches a running app with one command.

### Phase 2. Ingestion

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 2.1 | Produce the demo documents as real PDF and DOCX files | 3 | |
| 2.2 | Upload, file store, job status | 3 | 1.5 |
| 2.3 | PDF parser with text positions | 5 | 2.2 |
| 2.4 | Splitting by heading, whole tables | 5 | 2.3 |
| 2.5 | Local embeddings in batches | 2 | 2.4 |
| 2.6 | Versions, and going live in one step | 2 | 2.4 |
| 2.7 | Flag for instruction-like text | 1 | 2.4 |

**Done when** all eight demo documents are ingested, every passage has a page and a position, no table is cut, and a failed file leaves nothing behind.

### Phase 3. Retrieval and quality gate

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 3.1 | Write 180 test questions, split into development and held-out | 5 | 2.1 |
| 3.2 | Evaluation runner and metrics | 3 | 3.1 |
| 3.3 | Search by meaning, search by words, both baselines measured | 3 | 2.5, 3.2 |
| 3.4 | Fusion in SQL | 2 | 3.3 |
| 3.5 | Re-ranker comparison and decision (ADR 4) | 5 | 3.4 |
| 3.6 | Tune the limits on the development set | 3 | 3.5 |
| 3.7 | Gate in CI with a report on the pull request | 3 | 3.2 |
| 3.8 | Leak test: every question as every reader | 2 | 3.4 |

**Done when** recall at 4 is at least 0.90 on held-out questions, there are no leaks, and a deliberately worse change is blocked by CI.

### Phase 4. Answers

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 4.1 | Confirm that Spring AI exposes citations the way ADR 3 needs | 2 | |
| 4.2 | Prompt, passages as documents, mapping back to passage ids | 5 | 4.1, 3.5 |
| 4.3 | Evidence gate and citation check | 3 | 4.2 |
| 4.4 | Event stream with cancellation | 3 | 4.2 |
| 4.5 | Quoted passages when the model is unavailable | 2 | 4.4 |
| 4.6 | Support judge, with 100 hand-labelled claims | 5 | 4.2 |
| 4.7 | Attack documents in the evaluation | 1 | 4.3 |

**Done when** citation validity is 1.00, refusal metrics pass, no planted instruction is followed in the test set, and the judge agrees with at least 90% of the labels.

### Phase 5. Interface

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 5.1 | HTTP version of `RagClient`, types generated from OpenAPI | 3 | 4.4 |
| 5.2 | Real PDF pages, highlights from stored positions | 5 | 2.3 |
| 5.3 | Claims that arrive one by one, and claims with several sources | 3 | 5.1 |
| 5.4 | Sign-in, upload and grants | 5 | 2.2 |
| 5.5 | Question history that checks access | 2 | 5.1 |
| 5.6 | Quality page fed by evaluation results | 2 | 3.7 |
| 5.7 | Browser tests for the main paths | 1 | 5.3 |

**Done when** the six example questions work end to end on real files, the stroke lands on the right lines at every width, and lost connections are handled.

### Phase 6. Hardening

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 6.1 | Tests for threats T3 to T10 | 5 | 5.5 |
| 6.2 | Traces and metrics for each stage | 3 | 4.4 |
| 6.3 | Load test, then the vector index if it is needed | 3 | 6.2 |
| 6.4 | Limits per reader and a daily cost cap | 2 | 4.4 |
| 6.5 | Screen-reader and keyboard pass, fixes | 3 | 5.3 |
| 6.6 | Backup and a tested restore | 2 | |

**Done when** every threat has a passing test, targets Q5 to Q7 are met or the miss is documented, and a restore has been done once.

### Phase 7. Launch

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 7.1 | Public demo with invented documents only | 3 | 6.4 |
| 7.2 | README with real numbers and a 60-second video | 2 | 7.1 |
| 7.3 | Article: "Permissions belong in the database, also for RAG" | 5 | 6.1 |
| 7.4 | Licence, contribution guide, issue templates | 1 | |
| 7.5 | A test by someone who has never seen the project | 2 | 7.1 |

**Done when** a newcomer finds the source of an answer in under a minute without help, and every number in the README links to the run that produced it.

## Critical path

```mermaid
flowchart TB
  subgraph one["Safe data"]
    direction LR
    z["1.2 Compose"] --> a["1.3 Schema"] --> b["1.4 Row security"] --> c["1.5 Reader"] --> d["2.2 Upload"]
  end
  subgraph two["Good evidence"]
    direction LR
    e["2.3 PDF positions"] --> f["2.4 Splitting"] --> g["2.5 Embeddings"] --> h["3.3 Baselines"] --> i["3.4 Fusion"] --> j["3.5 Re-ranker"]
  end
  subgraph three["Working product"]
    direction LR
    k["4.2 Citations"] --> l["4.4 Stream"] --> m["5.1 Client"] --> n["5.5 History"] --> o["6.1 Threat tests"] --> q["7.3 Article"]
  end
  one --> two --> three
  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class z,a,b,c,d,f,g,h,i,l,m,n,o,q core
  class e,j,k mark
```

Yellow tasks carry the most uncertainty. Three pieces can start early and shorten the path: demo documents (2.1), test questions (3.1) and the citation check (4.1).

## Risks

| Risk | Chance | Impact | Response | First sign |
| --- | --- | --- | --- | --- |
| PDF positions are wrong, so the stroke lands on the wrong lines | High | High | Task 2.3 gets the most time. Fall back to highlighting the whole page section | Highlights off by a line in the demo files |
| The local re-ranker is too slow without a GPU | Medium | Medium | Smaller model, fewer candidates, or a model-based one | Over 400 ms for 20 passages in 3.5 |
| Spring AI does not expose what citations need | Medium | Medium | Call the Anthropic Java SDK directly behind the same interface | Result of 4.1 |
| Test questions are too easy | Medium | High | Reworded and unanswerable groups, held-out set, questions by a second person | Everything scores near 100% |
| Results change when a model is updated | Medium | Medium | Fixed model version, nightly run | Trend moves with no commit |
| The public demo is abused | Medium | Low | Limits, daily cap, quote-only mode | Unusual use |
| The scope grows | High | Medium | Requirements marked C wait until after launch | A task with no requirement |

## Definition of done

A task is finished when:

- it is merged through a pull request with all checks green;
- its behaviour has a test that would fail without it;
- the affected page in `docs/` is updated in the same pull request;
- a decision that would be hard to reverse has an ADR;
- it adds no new number to the README without a link to its run.

## How to follow progress

Each phase becomes a GitHub milestone and each task an issue with its ID in the title. A phase ends with a tagged release and a short note: what works, what was measured, what changed in the plan.
