# Cited RAG

Ask a question about your documents. Every claim in the answer leads to the page it came from.

![A question is asked, pages light up as they are searched, and a yellow stroke joins the answer to its source page](docs/images/demo.gif)

> **Status: design phase.** The interface works as a prototype in the browser. There is no backend and no language model yet. The plan for both is in [`docs/`](docs/README.md).

## What makes it different

- **Sources you can see.** Each claim is tied to one passage on one page, and the interface takes you there.
- **Permissions before ranking.** A page you may not open never enters the search.
- **It can say no.** If the documents do not hold the answer, you get a refusal and the closest pages.
- **Quality that can block a merge.** A set of test questions is planned to run on every pull request.

## Try the prototype

Needs Node.js 22 or later.

```bash
cd web
npm install
npm run dev
```

Three things to try:

1. Ask what to do when the bow door alarm sounds, and select each claim in the answer.
2. Ask who pays for the fuel if the charter is cancelled. Then change the reader from Ines to Tomas.
3. Open **Quality** and select a square.

`npm test` checks retrieval, refusals, permissions and citations. `npm run build` writes the whole demo to one HTML file.

## What is real and what is not

| Part | Now |
| --- | --- |
| Search, ranking, permissions, quality numbers | Computed in your browser, by a small stand-in engine |
| Search by meaning | Imitated with synonyms and letter patterns, not an embedding model |
| Answers | Written by hand for six questions. Other questions get the best passage, word for word |
| Quality numbers | Show how the test works. The engine was tuned on the same 19 questions |
| Halden Ferries and its documents | Invented |

## Where it is going

Planned stack: Java 25, Spring Boot, Spring AI, PostgreSQL with pgvector, React and TypeScript.

| Phase | Result |
| --- | --- |
| **0. Design** | Prototype and plan, ready for review |
| 1. Foundation | Database, sign-in, row-level security, CI |
| 2. Ingestion | PDF and DOCX files become passages with positions |
| 3. Retrieval | Hybrid search, re-ranking and the quality gate |
| 4. Answers | Cited claims from the model, or a refusal |
| 5. Interface | This prototype on the real API |
| 6. Hardening | Threat tests, load tests, accessibility |
| 7. Launch | Public demo, video and article |

Read the [delivery plan](docs/09-delivery-plan.md), the [architecture](docs/03-architecture.md) or the [full documentation](docs/README.md).
