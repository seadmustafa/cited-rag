# 1. Product brief

## The problem

Teams keep rules, contracts and manuals in long documents. A chat assistant can answer from them, but the reader still has to trust it. When a wrong answer costs money or safety, "the assistant said so" is not enough. People need to see the sentence the answer came from.

## The product in one paragraph

Cited RAG answers questions from a set of documents. Each claim in an answer is tied to one passage on one page, and the interface takes the reader there. It searches only pages the reader may open. When those pages do not hold the answer, it says so. A harder question can be split into several searches. Each organisation manages its own people, documents, limits and quality, and cannot see any other. A test run on every pull request measures whether all of this still works.

## Who uses it

| Role | Needs | Can | Cannot |
| --- | --- | --- | --- |
| **Reader** (Ines, deck officer) | A rule or a clause, fast, with proof | Ask, follow up, open sources, mark an answer as wrong, look back at own questions | See that a restricted document exists |
| **Document owner** (Tomas, fleet manager) | The right people reading the right version | Add, replace, compare and delete documents, choose groups, settle refused questions | Change documents owned by others |
| **Auditor** (Jonas, internal audit) | To show who saw what, and who allowed it | Read the full log | Change anything |
| **Administrator** (Mira, IT) | People, limits and settings under control | Invite and suspend people, set roles and groups, change search settings | Read documents, or what people asked |
| **Platform operator** (Sami) | Healthy, separate organisations | Create and suspend organisations, set spending limits | See names, documents or questions |

A person can hold several roles, except administrator together with auditor. Everyone in an organisation is a reader. The companies in the demo, Halden Ferries and Brygga Boatyard, are invented, and so are their documents.

## What it must do

Priorities: **M** must have for the first release, **S** should have, **C** could have.

| ID | Requirement | Priority | Phase |
| --- | --- | --- | --- |
| R1 | Ingest PDF, DOCX and Markdown, keeping page numbers, headings and whole tables | M | 2 |
| R2 | Search by meaning and by words, then merge and re-rank | M | 3 |
| R3 | Tie each claim to a passage the model was given | M | 4 |
| R4 | Open the source page with the passage highlighted | M | 6 |
| R5 | Filter by permission in the database, before anything is ranked | M | 1, 3 |
| R6 | Refuse when the readable documents do not hold the answer | M | 4 |
| R7 | Treat instructions found inside documents as text | M | 4, 8 |
| R8 | Fail a pull request when quality drops below the gate | M | 3 |
| R9 | Show how each passage moved through the ranking | S | 6 |
| R10 | Keep a history of a reader's own questions, tied to the pages that answered them, and let them delete any | M | 6 |
| R11 | Replace a document while old citations still point to the old version | M | 2 |
| R12 | Separate organisations completely, including search statistics | M | 1, 3 |
| R13 | Roles for reader, owner, auditor, administrator and operator | M | 1, 7 |
| R14 | Invite, suspend and group people, and show why someone can open a document | M | 7 |
| R15 | Let owners choose the groups for their documents and see failed files | M | 2, 7 |
| R16 | Log every question, access change and settings change | M | 1, 7 |
| R17 | Split a hard question into several searches, with a step limit | M | 5 |
| R18 | Turn refused and wrong answers into test questions | M | 7 |
| R19 | Test new search settings before they can be saved | M | 7 |
| R20 | Limit model spending for each organisation | M | 4, 7 |
| R21 | Sign in through Keycloak, with password reset | M | 0, 1 |
| R22 | Join by invitation, and arrive with the groups an administrator chose | M | 7 |
| R23 | Understand a follow-up question, and show what was searched for | M | 4, 6 |
| R24 | Delete a document, after showing who and what it affects | M | 2, 7 |
| R25 | Compare two versions of a document, passage by passage | S | 6 |
| R26 | Read scanned documents with OCR | C | after release |

## Quality targets

These are goals, not results. Nothing has been measured on the real system yet.

| ID | Quality | Target | How it is checked |
| --- | --- | --- | --- |
| Q1 | Right passage in the top four | at least 90% of held-out questions | Evaluation run, on every pull request |
| Q2 | Citations that point to a passage the model was given | 100% | Check on every answer, at run time and in tests |
| Q3 | Restricted passages returned to the wrong reader | 0 | Every test question asked as every person, in every organisation |
| Q4 | Unanswerable questions refused | at least 90% | Evaluation run |
| Q5 | First claim on screen | under 3 seconds at the 95th percentile | Load test, phase 8 |
| Q6 | Retrieval, without the model | under 400 ms at the 95th percentile | Load test, phase 8 |
| Q7 | Research run, start to finish | under 20 seconds at the 95th percentile | Load test, phase 8 |
| Q8 | Accessibility | WCAG 2.2 level AA | Automated checks, plus keyboard and screen-reader passes |

## After version 1

These are wanted, and left out on purpose: single sign-on with a company's own accounts, documents from Google Drive and SharePoint, e-mail notifications, OCR for scans, and more languages.

## Out of scope

- General chat. Every answer comes from the documents or is a refusal.
- Editing documents. The source files stay where they are.
- Reading by an administrator "to help". There is an access preview instead.
- Payment and invoices for organisations. Limits are enforced, but nobody is billed.
- Training or fine-tuning a model.

## What the project should prove

This is a public portfolio project. A visitor should be able to check five engineering claims in a few minutes:

1. Answers can be verified, not only generated.
2. Permissions hold even when the application code has a bug.
3. Quality is a number that can block a merge.
4. The people who run the system do not need to be able to read it.
5. The interface makes a complex pipeline understandable.
