# Cited RAG

Ask a question about your documents. Every claim in the answer leads to the page it came from.

![A question is asked, pages light up as they are searched, and a yellow stroke joins the answer to its source page](docs/images/demo.gif)

> **Status: design phase.** The interface works as a prototype in the browser. There is no backend and no language model yet. The plan for both is in [`docs/`](docs/README.md).

## What makes it different

- **Sources you can see.** Each claim is tied to one passage on one page, and the interface takes you there.
- **Permissions before ranking.** A page you may not open never enters the search.
- **Administrators cannot read.** Roles decide what you can do, groups decide what you can read. Running the system opens no document.
- **Organisations stay apart.** Separate people, documents, limits and search statistics.
- **Hard questions in steps.** Research mode runs several searches, follows references between clauses, and shows what it could not find.
- **It can say no.** If the documents do not hold the answer, you get a refusal and the closest pages.
- **Quality that can block a merge.** A set of test questions is planned to run on every pull request.

## Try the prototype

Needs Node.js 22 or later.

```bash
cd web
npm install
npm run dev
```

Things to try, with the account menu in the top corner:

1. As **Ines**, ask what to do when the bow door alarm sounds, and select each claim.
2. Ask who pays for the fuel if the charter is cancelled. She gets a refusal.
3. As **Mira**, the administrator, add Ines to Fleet office. Go back to Ines and ask again.
4. As **Ruth**, turn on **Research** and pick the second example.
5. As **Tomas**, add a document of your own and ask about it.
6. As **Mira**, lower the evidence needed under **Settings** until the gate fails.
7. As **Sami**, the platform operator, look at what can and cannot be seen.

`npm test` checks retrieval, refusals, citations, research, roles and the separation of organisations. `npm run build` writes the whole demo to one HTML file.

## What is real and what is not

| Part | Now |
| --- | --- |
| Search, ranking, permissions, quality numbers | Computed in your browser, by a small stand-in engine |
| Search by meaning | Imitated with synonyms and letter patterns, not an embedding model |
| Answers | Written by hand for six questions. Other questions get the best passage, word for word |
| Roles, groups, organisations, log, review, settings | Work, in memory. Reloading the page resets them |
| Research | Real searches. The plan is written by hand for two questions, and others are split at commas and "and" |
| Adding documents | Text and Markdown. No PDF yet |
| Cost | An estimate from list prices. Nothing is billed |
| Sign-in | A menu. Anyone can be anyone |
| Quality numbers | Show how the test works. The engine was tuned on the same 19 questions |
| Halden Ferries, Brygga Boatyard and their documents | Invented |

## Where it is going

Planned stack: Java 25, Spring Boot, Spring AI, PostgreSQL with pgvector, React and TypeScript.

| Phase | Result |
| --- | --- |
| **0. Design** | Prototype and plan, ready for review |
| 1. Foundation | Organisations, roles, row-level security, log, CI |
| 2. Ingestion | PDF and DOCX files become passages with positions |
| 3. Retrieval | Hybrid search, re-ranking and the quality gate |
| 4. Answers | Cited claims from the model, or a refusal |
| 5. Research | Several searches for one question |
| 6. Reader interface | The reader side on the real API |
| 7. Administration | People, documents, review, log, settings, organisations |
| 8. Hardening | Threat tests, load tests, accessibility |
| 9. Launch | Public demo, video and article |

Read the [delivery plan](docs/09-delivery-plan.md), the [architecture](docs/03-architecture.md) or the [full documentation](docs/README.md).
