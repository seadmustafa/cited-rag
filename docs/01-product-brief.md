# 1. Product brief

## The problem

Teams keep rules, contracts and manuals in long documents. A chat assistant can answer from them, but the reader still has to trust it. When a wrong answer costs money or safety, "the assistant said so" is not enough. People need to see the sentence the answer came from.

## The product in one paragraph

Cited RAG answers questions from a set of documents. Each claim in an answer is tied to one passage on one page, and the interface takes the reader there. It searches only pages the reader may open. When those pages do not hold the answer, it says so. A test run on every pull request measures whether all of this still works.

## Who uses it

| Reader | Needs | What a bad answer costs |
| --- | --- | --- |
| **Deck officer** (Ines Dahl) | A rule or procedure, fast, during a shift | An unsafe action |
| **Fleet manager** (Tomas Berg) | Contract and maintenance facts across several documents | Money, or a breached contract |
| **Legal counsel** (Ruth Amsel) | The exact clause, ready to quote | Advice based on wording that is not there |
| **Document owner** | Certainty that restricted pages stay restricted | A leak |
| **Engineer on the project** | To know if a change made search better or worse | A silent loss of quality |

The company, Halden Ferries, and all its documents are invented for the demo.

## What it must do

Priorities: **M** must have for the first release, **S** should have, **C** could have.

| ID | Requirement | Priority | Phase |
| --- | --- | --- | --- |
| R1 | Ingest PDF, DOCX and Markdown, keeping page numbers, headings and whole tables | M | 2 |
| R2 | Search by meaning and by words, then merge and re-rank | M | 3 |
| R3 | Tie each claim to a passage the model was given | M | 4 |
| R4 | Open the source page with the passage highlighted | M | 5 |
| R5 | Filter by permission in the database, before anything is ranked | M | 1, 3 |
| R6 | Refuse when the readable documents do not hold the answer | M | 4 |
| R7 | Treat instructions found inside documents as text | M | 4, 6 |
| R8 | Fail a pull request when quality drops below the gate | M | 3 |
| R9 | Show how each passage moved through the ranking | S | 5 |
| R10 | Keep a history of a reader's own questions | S | 5 |
| R11 | Replace a document while old citations still point to the old version | S | 2 |
| R12 | Read scanned documents with OCR | C | after release |
| R13 | Let the model plan several searches for one question | C | after release, only if tests show a gain |

## Quality targets

These are goals, not results. Nothing has been measured on the real system yet.

| ID | Quality | Target | How it is checked |
| --- | --- | --- | --- |
| Q1 | Right passage in the top four | at least 90% of held-out questions | Evaluation run, on every pull request |
| Q2 | Citations that point to a passage the model was given | 100% | Check on every answer, at run time and in tests |
| Q3 | Restricted passages returned to the wrong reader | 0 | Every test question asked as every reader |
| Q4 | Unanswerable questions refused | at least 90% | Evaluation run |
| Q5 | First claim on screen | under 3 seconds at the 95th percentile | Load test, phase 6 |
| Q6 | Retrieval, without the model | under 400 ms at the 95th percentile | Load test, phase 6 |
| Q7 | Accessibility | WCAG 2.2 level AA | Automated checks, plus keyboard and screen-reader passes |

## Out of scope

- General chat. Every answer comes from the documents or is a refusal.
- Editing documents. The source files stay where they are.
- Several customers in one installation.
- Training or fine-tuning a model.

## What the project should prove

This is a public portfolio project. A visitor should be able to check four engineering claims in a few minutes:

1. Answers can be verified, not only generated.
2. Permissions hold even when the application code has a bug.
3. Quality is a number that can block a merge.
4. The interface makes a complex pipeline understandable.
