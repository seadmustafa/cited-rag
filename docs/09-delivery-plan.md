# 9. Delivery plan

## Phases

```mermaid
flowchart LR
  P0["<b>0. Design</b><br/>prototype, plan"]
  P1["<b>1. Foundation</b><br/>organisations, roles, CI"]
  P2["<b>2. Ingestion</b><br/>files to passages"]
  P3["<b>3. Retrieval</b><br/>search and quality gate"]
  P4["<b>4. Answers</b><br/>claims and refusals"]
  P5["<b>5. Research</b><br/>several searches"]
  P6["<b>6. Reader interface</b><br/>prototype on real API"]
  P7["<b>7. Administration</b><br/>people, log, settings"]
  P8["<b>8. Hardening</b><br/>security, speed, access"]
  P9["<b>9. Launch</b><br/>demo and write-up"]

  P0 --> P1 --> P2 --> P3 --> P4 --> P5 --> P8 --> P9
  P4 --> P6 --> P8
  P3 --> P7 --> P8

  classDef done fill:#ffe03a,stroke:#1d1316,color:#1d1316
  classDef next fill:#64182a,stroke:#64182a,color:#fff
  classDef later fill:#fff,stroke:#64182a,color:#1d1316
  class P0,P1,P2,P3,P4,P5 done
  class P6 next
  class P7,P8,P9 later
```

| Phase | Outcome a visitor can see | Size | Requirements |
| --- | --- | --- | --- |
| 0. Design | A clickable prototype of every screen, sign-in through Keycloak, and this plan | **Ready for review** | R21 |
| 1. Foundation | `docker compose up` starts an app with two organisations that cannot see each other | 25, **done** | R5, R12, R13, R16, R21 |
| 2. Ingestion | Upload a PDF and get its passages with their place on the page | 23, **done** | R1, R11, R15, R24 |
| 3. Retrieval | Real quality numbers, enforced by CI | 26, **done** | R2, R5, R8, R12 |
| 4. Answers | Ask by API and get cited claims or a refusal | 29, **built, not measured** | R3, R6, R7, R20, R23 |
| 5. Research | A hard question, answered in visible steps | 14, **built, not measured** | R17 |
| 6. Reader interface | The prototype's reader side, on real documents | 24, **ready for review** | R4, R9, R10, R23, R25 |
| 7. Administration | People, documents, review, log, settings and organisations | 35 | R13 to R16, R18 to R20, R22, R24 |
| 8. Hardening | Security tests, load numbers, accessibility report | 29 | R7 |
| 9. Launch | A public demo, a video and an article | 13 | |

Size is in points: 1 is trivial, 2 small, 3 medium, 5 large, 8 should be split. The total is 218, 3 more than at the start, for task 8.8. Everything in the table is part of version 1. There are no dates here, because no work has been timed yet. After phase 1 the pace is known and dates can be added.

**Part of phase 1 is already done.** Signing in needed Keycloak, so these pieces came early: the identity provider with its demo people (half of 1.2), the browser side of sign-in (part of 1.5) and the screens around it (most of 6.4). The points above count only what was left when phase 1 began.

**Organisations and roles are in phase 1, not added later.** Both touch every table and every query. Adding them to a finished system means checking every line again.

**The quality gate is in phase 3, before the first generated answer.** If retrieval does not find the right passage, no prompt can fix it.

## Milestones

```mermaid
flowchart LR
  A(["<b>A. It is safe</b><br/>end of phase 1<br/>no hidden row, no crossed organisation"])
  B(["<b>B. It finds</b><br/>end of phase 3<br/>recall gate passes on held-out questions"])
  C(["<b>C. It answers</b><br/>end of phase 5<br/>every claim has a valid source,<br/>every gap is shown"])
  D(["<b>D. It can be run</b><br/>end of phase 7<br/>an administrator needs no developer"])
  E(["<b>E. It ships</b><br/>end of phase 9<br/>public demo is live"])
  A --> B --> C --> D --> E
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class A,B,C,D,E mark
```

Each milestone is a point to stop and decide. If B fails, phase 4 does not start.

## Work breakdown

### Phase 1. Foundation

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 1.1 | Repository layout, `api/` with Spring Boot, module boundary test | 2 | |
| 1.2 | Compose file: add PostgreSQL with pgvector and MinIO. *Keycloak and the demo people: done* | 1 | |
| 1.3 | Database migrations: organisations, people, roles, groups, documents, passages, grants | 5 | 1.2 |
| 1.4 | Row-level security: organisation first, then group or owner, and the database roles | 5 | 1.3 |
| 1.5 | Check Keycloak's token, find the person, set person and organisation for each transaction. *Browser side: done* | 2 | 1.4 |
| 1.6 | CI: build, tests on real PostgreSQL, web checks | 2 | 1.1 |
| 1.7 | Rules for roles, moved from the prototype with their tests | 3 | 1.5 |
| 1.8 | Append-only log, written in the same transaction as the change | 2 | 1.3 |
| 1.9 | Permission tests for threats T1, T2, T11 and T13 | 3 | 1.7, 1.8 |

**Done when** a query that forgets its filter still gets no hidden row, a grant across organisations cannot be stored, a reused connection carries no identity, no administrator can open a document for themselves, and a new machine reaches a running app with one command.

**State: done.** Every point in that list has a test. Three things changed on the way:

- **MinIO is not in the compose file.** Its open-source edition has [reached its end of life](https://www.docker.com/blog/minio-end-of-life-how-to-stay-patched-and-audit-ready-with-docker-els/). Task 2.2 is the first to store a file, so it chooses the replacement.
- **Only rules with something to act on were moved.** Those for people, grants and organisations are on the server. Those for publishing, deleting, inviting, reviewing and settings come with the tables and screens they need.
- **The interface still used its own data.** That was always phase 6.

### Phase 2. Ingestion

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 2.1 | Produce the demo documents as real PDF and DOCX files | 3 | |
| 2.2 | Choose the file store. Upload, job status | 3 | 1.5 |
| 2.3 | PDF parser with text positions | 5 | 2.2 |
| 2.4 | Splitting by heading, whole tables | 5 | 2.3 |
| 2.5 | Local embeddings in batches | 2 | 2.4 |
| 2.6 | Versions, and going live in one step | 2 | 2.4 |
| 2.7 | Flag for instruction-like text | 1 | 2.4 |
| 2.8 | Delete a document with its versions, claims and files, and count the impact first | 2 | 2.6 |

**Done when** all demo documents are ingested, every passage has a page and a position, no table is cut, a failed file leaves nothing behind, and no text of a deleted document can be found in any table.

**State: done.** Every point in that list has a test. The demo files are read and compared word by word with the text they were made from. Five things changed on the way:

- **The file store is Versity S3 Gateway.** [ADR 11](adr/0011-file-store.md) says why.
- **The embedding model is English only.** The plan named a multilingual one. [ADR 12](adr/0012-local-embeddings.md) explains the change and how to undo it.
- **Word and Markdown get a reading copy.** They have no fixed pages, so we set them as a PDF. The stroke needs a place to land.
- **"Claims" in 2.8 and test questions in the impact wait** for the tables of phases 3 and 4.
- **The parser is not isolated yet.** It has limits for size, pages and time, but shares a process with the API. Task 8.8 is new.

### Phase 3. Retrieval and quality gate

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 3.1 | Write 180 single-search test questions, split into development and held-out | 5 | 2.1 |
| 3.2 | Evaluation runner and metrics | 3 | 3.1 |
| 3.3 | Search by meaning, search by words, both baselines measured | 3 | 2.5, 3.2 |
| 3.4 | Fusion in SQL | 2 | 3.3 |
| 3.5 | Re-ranker comparison and decision (ADR 4) | 5 | 3.4 |
| 3.6 | Tune the limits on the development set | 3 | 3.5 |
| 3.7 | Gate in CI with a report on the pull request | 3 | 3.2 |
| 3.8 | Leak test: every question as every person in every organisation | 2 | 3.4 |

**Done when** recall at 4 is at least 0.90 on held-out questions, there are no leaks, and a deliberately worse change is blocked by CI.

**State: done, and milestone B is reached.** Recall at 4 is 0.96 on the held-out questions, with no leaks in 1,440 searches. The [results](08-evaluation.md#results) say what that does and does not prove. Three things to know:

- **The re-ranker is small and local.** [ADR 4](adr/0004-reranker-by-measurement.md) has the comparison.
- **The score cannot refuse by itself.** [The attempt](08-evaluation.md#when-to-refuse) failed on the held-out questions, so task 4.3 starts with that knowledge.
- **CI turns red, but GitHub still allows the merge** until the check "API, on a real PostgreSQL" is required for `main` in the repository's settings.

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
| 4.8 | Token counting, and quotes when an organisation reaches its limit | 3 | 4.5 |
| 4.9 | Rewrite a follow-up from questions only (ADR 10) | 3 | 4.4 |
| 4.10 | Test group for follow-ups, compared with the same questions in full | 2 | 4.9 |

**Done when** citation validity is 1.00, refusal metrics pass, no planted instruction is followed in the test set, and the judge agrees with at least 90% of the labels.

**State: built, and waiting for its measurement.** All ten tasks have their code and tests. The line above cannot be ticked yet:

- **No real answer has been measured.** It takes a paid key, [one secret and one click](../evaluation/README.md#answers-from-the-real-model), and about three dollars.
- **The 100 labels were made by Claude.** Task 4.6 asks for a hand. A person should go through them.
- **Spring AI is not used for answers.** It loses which sentence a citation belongs to. [ADR 3](adr/0003-api-citations.md) has the finding.
- **Rewriting follow-ups may not pay.** The reader's own words already find [almost as much](08-evaluation.md#follow-ups).

### Phase 5. Research

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 5.1 | Planner that returns two to four questions, and checks on its output | 3 | 4.2 |
| 5.2 | Step runner with limit, cancellation and gaps | 3 | 5.1, 4.4 |
| 5.3 | Follow-up rule for clause references | 2 | 5.2 |
| 5.4 | Test group with several steps, coverage and gap metrics | 3 | 5.2 |
| 5.5 | Comparison with one search, and the decision | 2 | 5.4 |
| 5.6 | Attack documents in research mode | 1 | 5.2 |

**Done when** coverage is clearly better than one search on held-out questions, every unanswered part is shown as a gap, and no run passes six steps.

**State: built, and the decision of task 5.5 is open.** No run passes six steps, and every planned step stays visible. The other two conditions need the real model, and the first may fail:

- **One search already reaches every passage on the held-out questions.** So research cannot reach more there. [The comparison](08-evaluation.md#research) says what it can still be good for.
- **If the run with the real model shows no clear gain**, the simpler option is one search that keeps 12 passages. Then research would have to earn its place by showing gaps alone, or go.

### Phase 6. Reader interface

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 6.1 | HTTP version of `RagClient`, types generated from OpenAPI | 3 | 4.4 |
| 6.2 | Real PDF pages, highlights from stored positions | 5 | 2.3 |
| 6.3 | Claims that arrive one by one, and claims with several sources | 3 | 6.1 |
| 6.4 | Roles from the API instead of the page, and expired sessions. *Sign-in screens: done* | 1 | 1.7 |
| 6.5 | Question history that checks access, and marking an answer as wrong | 3 | 6.1 |
| 6.6 | Research steps from the live stream | 2 | 5.2, 6.3 |
| 6.7 | Browser tests for the main paths | 2 | 6.3 |
| 6.8 | Compare two versions, passage by passage | 3 | 2.6 |
| 6.9 | Conversation with follow-ups on the real stream | 2 | 4.9, 6.3 |

**Done when** the example questions work end to end on real files, the stroke lands on the right lines at every width, and lost connections are handled.

**State: ready for review.** [Ten browser tests](../web/e2e/reader.test.mjs) cover those conditions, on the packaged app with real sign-ins. Good to know:

- **Without a key the browser shows quotes.** Claims with several sources, and written answers, were tested with a prepared stream.
- **The API sends one event more.** `passages` says where each passage is, so pages can light up while the search runs.
- **A whole PDF is fetched to show one page.** That is fine for the demo files. Long documents need loading in parts, which belongs to phase 8.
- **The screens for administration are not in the real app yet.** They stay in the demo until phase 7 gives them an API. Uploading a document still needs the terminal.
- **A mark for a wrong answer is stored and waits.** The review queue is task 7.4.

### Phase 7. Administration

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 7.1 | People: invitations through Keycloak, suspension, roles, groups | 5 | 1.7 |
| 7.2 | Access preview with reasons, without text | 3 | 7.1 |
| 7.3 | Documents: upload, versions, groups, deletion, failed files | 5 | 2.6 |
| 7.4 | Review queue and test questions for each organisation | 5 | 3.2, 6.5 |
| 7.5 | Settings with a trial run, and the gate on the server | 3 | 3.7 |
| 7.6 | Usage, estimate and monthly limit | 3 | 4.8 |
| 7.7 | Log with fields by role, search and export | 3 | 1.8 |
| 7.8 | Organisations: create, limit, suspend, separation check | 3 | 1.4 |
| 7.9 | Quality page from evaluation results | 2 | 3.7 |
| 7.10 | Browser tests as each role | 3 | 7.1 |

**Done when** a new organisation can be created, filled, used and suspended without a developer, every change shows in the log, and each role sees only its own screens, in the interface and through the API.

### Phase 8. Hardening

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 8.1 | Tests for the remaining threats in [Security](07-security.md) | 5 | 6.5, 7.4, 7.8 |
| 8.2 | Traces and metrics for each stage | 3 | 4.4 |
| 8.3 | Load test with many organisations, then the vector index if it is needed | 5 | 8.2 |
| 8.4 | Limits per reader, and fair sharing between organisations | 3 | 7.6 |
| 8.5 | Screen-reader and keyboard pass on every screen, fixes | 5 | 7.3 |
| 8.6 | Backup, a tested restore, and export of one organisation | 3 | |
| 8.7 | Keycloak outside a laptop: own database, HTTPS, no demo accounts, updates | 2 | 1.5 |
| 8.8 | Move the worker into its own container with a memory limit and no network but the database and the store. Remove files without a row | 3 | 2.3 |

**Done when** every threat has a passing test, targets Q5 to Q8 are met or the miss is documented, and a restore has been done once.

### Phase 9. Launch

| ID | Task | Points | Needs |
| --- | --- | --- | --- |
| 9.1 | Public demo with invented documents only | 3 | 8.4 |
| 9.2 | README with real numbers and a 60-second video | 2 | 9.1 |
| 9.3 | Article: "The administrator who cannot read: permissions in a RAG system" | 5 | 8.1 |
| 9.4 | Licence, contribution guide, issue templates | 1 | |
| 9.5 | A test by someone who has never seen the project | 2 | 9.1 |

**Done when** a newcomer finds the source of an answer in under a minute without help, and every number in the README links to the run that produced it.

## Critical path

```mermaid
flowchart TB
  subgraph one["Safe data"]
    direction LR
    z["1.2 Compose"] --> a["1.3 Schema"] --> b["1.4 Row security"] --> c["1.5 Sign-in"] --> d["2.2 Upload"]
  end
  subgraph two["Good evidence"]
    direction LR
    e["2.3 PDF positions"] --> f["2.4 Splitting"] --> g["2.5 Embeddings"] --> h["3.3 Baselines"] --> i["3.4 Fusion"] --> j["3.5 Re-ranker"]
  end
  subgraph three["Working product"]
    direction LR
    k["4.2 Citations"] --> l["4.4 Stream"] --> m["6.1 Client"] --> n["6.5 Feedback"] --> r["7.4 Review"]
  end
  subgraph four["Ready to show"]
    direction LR
    o["8.1 Threat tests"] --> q["9.3 Article"]
  end
  one --> two --> three --> four
  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class z,a,b,c,d,f,g,h,i,l,m,n,r,o,q core
  class e,j,k mark
```

Yellow tasks carry the most uncertainty. Three pieces can start early and shorten the path: demo documents (2.1), test questions (3.1) and the citation check (4.1).

## Risks

| Risk | Chance | Impact | Response | First sign |
| --- | --- | --- | --- | --- |
| PDF positions are wrong, so the stroke lands on the wrong lines | High | High | Task 2.3 gets the most time. Fall back to highlighting the whole page section | Highlights off by a line in the demo files |
| The local re-ranker is too slow without a GPU | Medium | Medium | Smaller model, fewer candidates, or a model-based one | Over 400 ms for 20 passages in 3.5 |
| Spring AI does not expose what citations need. *Happened* | Medium | Medium | Call the Anthropic Java SDK directly behind the same interface. *Done* | Result of 4.1 |
| A policy mistake opens a path between organisations | Low | Very high | Restrictive policies, foreign keys with `org_id`, T11 on every pull request | Any crossed row in a test |
| A person differs between Keycloak and our tables | Medium | Medium | Our table decides. A nightly check lists the differences | An invited person who cannot get in |
| Research costs more than it gives | Medium | Medium | Step limit, decision in 5.5, mode stays off if it does not win | Coverage equal to one search |
| Version 1 is large for one maintainer | High | High | Milestones A to E each leave something usable. After D, launch can go first and hardening of rare cases can follow | A phase takes twice its points |
| Test questions are too easy | Medium | High | Reworded and unanswerable groups, held-out set, questions by a second person | Everything scores near 100% |
| Results change when a model is updated | Medium | Medium | Fixed model version, nightly run | Trend moves with no commit |
| The public demo is abused | Medium | Low | Limits, daily cap, quote-only mode | Unusual use |
| The scope grows again | High | Medium | New ideas go to a list for version 2 | A task with no requirement |

## Definition of done

A task is finished when:

- it is merged through a pull request with all checks green;
- its behaviour has a test that would fail without it;
- the affected page in `docs/` is updated in the same pull request;
- a decision that would be hard to reverse has an ADR;
- it adds no new number to the README without a link to its run.

## How to follow progress

Each phase becomes a GitHub milestone and each task an issue with its ID in the title. A phase ends with a tagged release and a short note: what works, what was measured, what changed in the plan.
