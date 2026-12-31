# Cited RAG

Ask a question about your documents. Every claim in the answer leads to the page it came from.

![A question is asked, pages light up as they are searched, and a yellow stroke joins the answer to its source page](docs/images/demo.gif)

> **Status: phase 3 of 9, finding the right passage.** The API signs people in through Keycloak, enforces organisations, roles and groups in PostgreSQL, and turns PDF, Word and Markdown files into passages that know their place on the page. Search by meaning and by words is built and [measured](docs/08-evaluation.md#results), but has no address in the API before phase 4. The interface is still a prototype that runs in the browser on its own invented data, and there is no language model yet. The plan is in [`docs/`](docs/README.md).

## What makes it different

- **Sources you can see.** Each claim is tied to one passage on one page, and the interface takes you there.
- **Questions that build on each other.** Ask "And how fast is it paid?" and see what was really searched for.
- **Permissions before ranking.** A page you may not open never enters the search.
- **Administrators cannot read.** Roles decide what you can do, groups decide what you can read. Running the system opens no document.
- **Organisations stay apart.** Separate people, documents, limits and search statistics.
- **Hard questions in steps.** Research mode runs several searches, follows references between clauses, and shows what it could not find.
- **It can say no.** If the documents do not hold the answer, you get a refusal and the closest pages.
- **Old answers stay honest.** Your history shows when a source was replaced, and what changed in it.
- **Quality that can block a merge.** 180 test questions run on every pull request. On the ones held back from tuning, 96% of the right passages are in the top four.

## Start everything

Needs Docker.

```bash
docker compose up -d --wait
```

The first start builds the images and takes a few minutes. If you ran an earlier version, run `docker compose down` first, so that Keycloak reads its new settings.

Open http://localhost:5173. Keycloak asks who you are, on pages in the project's own design. Every demo account has the password `harbour-demo-26`:

| E-mail | Role |
| --- | --- |
| `ines@halden.example` | Reader |
| `tomas@halden.example`, `ruth@…`, `elin@…` | Document owners |
| `jonas@halden.example` | Auditor |
| `mira@halden.example` | Administrator |
| `per@halden.example` | Suspended |
| `anja@brygga.example`, `leo@…` | A second organisation |
| `sami@cited-rag.example` | Platform operator |

To see an invitation from start to finish, run this from the main folder and open the e-mail at http://localhost:8025:

```bash
node keycloak/invite.mjs halden kari@halden.example Kari Lie
```

### Ask the API as somebody

The interface moves to the API in phase 6. Until then a small script signs in like a browser and shows what the server answers. It needs Node.js 22 or later.

```bash
node keycloak/ask-as.mjs ines@halden.example /api/documents
node keycloak/ask-as.mjs leo@brygga.example /api/documents
node keycloak/ask-as.mjs mira@halden.example /api/admin/documents
```

At the first start the invented documents in [`demo/files`](demo/files) are uploaded and read, which takes a few seconds. Then Ines gets five documents. Leo, in the other organisation, gets two different ones. Mira, the administrator, gets the titles of all eight in her organisation, but `/api/documents` gives her only the three she may read.

Add a document of your own. `groupIds` says who may open it, and Tomas's groups are in `/api/me`:

```bash
node keycloak/ask-as.mjs tomas@halden.example /api/me
node keycloak/ask-as.mjs tomas@halden.example /api/documents POST @my.pdf groupIds=<group id>
node keycloak/ask-as.mjs tomas@halden.example /api/jobs/<job id>
node keycloak/ask-as.mjs tomas@halden.example /api/documents/<document id>/pages/1
```

`node keycloak/check.mjs` signs in as six people, adds and deletes a document, and checks that the walls hold.

### Work on the interface

```bash
docker compose stop web
cd web
npm install
npm run dev:keycloak
```

Keycloak's own console is at http://localhost:8081, with `admin` and `admin`. These passwords are public, so use this setup on your own computer only.

## Try it without Docker

```bash
cd web
npm install
npm run dev
```

Here the sign-in is simulated: pick a person, no password. The account menu in the top corner switches between them. Things to try:

1. As **Ines**, ask what to do when the bow door alarm sounds, and select each claim. Then ask "Has it happened before?"
2. Open **History**, pick the sprinkler question at the bottom and see what changed in the manual since.
3. Ask who pays for the fuel if the charter is cancelled. She gets a refusal.
4. As **Mira**, the administrator, add Ines to Fleet office. Go back to Ines and ask again.
5. As **Ruth**, turn on **Research** and pick the second example.
6. As **Tomas**, add a document of your own and ask about it. Then delete it.
7. As **Mira**, invite somebody, and open the invitation as that person.
8. As **Mira**, lower the evidence needed under **Settings** until the gate fails.
9. As **Sami**, the platform operator, look at what can and cannot be seen.

## Tests

```bash
cd api && ./mvnw verify   # needs Docker and Java 25
cd web && npm test
```

Search has a test of its own kind: [180 questions](evaluation/README.md), a report, and a limit it may not fall below.

The API tests run on a real PostgreSQL and a real file store, with the real embedding model. Every demo file is read and compared with the text it was made from. Some of them skip the application and send SQL that a bug could send, to show that [the database alone](docs/07-security.md#how-a-permission-is-enforced) keeps the rows apart.

In the web app, `npm test` checks retrieval, refusals, citations, research, follow-ups, version comparison, roles and the separation of organisations. `npm run build` writes the whole demo to one HTML file.

## What is real and what is not

| Part | Now |
| --- | --- |
| Search, ranking, permissions, quality numbers | Computed in your browser, by a small stand-in engine |
| Search by meaning | Imitated with synonyms and letter patterns, not an embedding model |
| Answers | Written by hand for seven questions. Other questions get the best passage, word for word |
| API: people, roles, groups, organisations, grants, log | Real, in PostgreSQL with row-level security. The interface does not use it yet |
| The same screens in the interface | Work, in memory. Reloading the page resets them |
| Research | Real searches. The plan is written by hand for two questions, and others are split at commas and "and" |
| Follow-ups | Rewritten by hand for eight. Others are joined to the question before |
| API: uploading, versions, passages with positions, deletion | Real, for PDF, Word and Markdown. Scans are refused, because there is no text recognition |
| Embeddings in the API | Real, from a local English model |
| Search in the API | Real, with two searches, a merge and a re-ranking model. Only the tests use it before phase 4 |
| Adding documents in the interface | Text and Markdown only |
| Cost | An estimate from list prices. Nothing is billed |
| Sign-in with Docker | Real: Keycloak, passwords, sessions, invitations by e-mail |
| Protection behind the sign-in | Real in the API. The interface still carries its invented documents in the page, so it protects nothing |
| Sign-in without Docker | Simulated |
| Quality numbers | Show how the test works. The engine was tuned on the same 19 questions |
| Halden Ferries, Brygga Boatyard and their documents | Invented |

## Where it is going

Planned stack: Java 25, Spring Boot, Spring AI, PostgreSQL with pgvector, Keycloak, React and TypeScript.

| Phase | Result |
| --- | --- |
| **0. Design** | Prototype, sign-in and plan, ready for review |
| **1. Foundation** | Organisations, roles, row-level security, log, CI |
| **2. Ingestion** | PDF and DOCX files become passages with positions |
| **3. Retrieval** | Hybrid search, re-ranking and the quality gate. Ready for review |
| 4. Answers | Cited claims from the model, or a refusal |
| 5. Research | Several searches for one question |
| 6. Reader interface | The reader side on the real API |
| 7. Administration | People, documents, review, log, settings, organisations |
| 8. Hardening | Threat tests, load tests, accessibility |
| 9. Launch | Public demo, video and article |

Read the [delivery plan](docs/09-delivery-plan.md), the [architecture](docs/03-architecture.md) or the [full documentation](docs/README.md).
