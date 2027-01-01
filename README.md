# Cited RAG

Ask a question about your documents. Every claim in the answer leads to the page it came from.

![A question is asked, pages light up as they are searched, and a yellow stroke joins the answer to its source page](docs/images/demo.gif)

> **Status: phase 6 of 9, the reader interface on the real API.** The API signs people in through Keycloak, enforces organisations, roles and groups in PostgreSQL, and turns PDF, Word and Markdown files into passages that know their place on the page. It finds the best passages, sends them to Claude, and shows only sentences that come back with a source. A hard question can be answered in up to six steps. Search is [measured](docs/08-evaluation.md#results). **The answers of the real model are not measured yet**, because that needs a paid key. The screens for asking, reading and history now run on that API and show the real PDF pages. The screens for administration exist only in the demo without a server, until phase 7. The plan is in [`docs/`](docs/README.md).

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

The first start builds the images and takes a few minutes. If you ran a version from before phase 4, run `docker compose down -v` once. It deletes the demo data, including documents you added, because the demo accounts have new ids. From then on, `docker compose down` is enough before an update, and your documents stay.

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

Sign in as Ines and ask one of the questions on the table. Without a key for Claude, the answer is the best passages, word for word, and the page says so. Three things to try:

1. Ask how often the car deck sprinklers are tested, then select each passage. The stroke lands on the lines of the real PDF.
2. Turn on **Research** and ask something with two parts.
3. Open **History**, mark the answer as wrong, or delete the question.

Administrators, auditors and document owners can ask and read here too. Their own screens come in phase 7, and until then the API does that work from a terminal, as shown below.

To see an invitation from start to finish, run this from the main folder and open the e-mail at http://localhost:8025:

```bash
node keycloak/invite.mjs halden kari@halden.example Kari Lie
```

### Ask the API as somebody

A small script signs in like a browser and shows what the server answers. It needs Node.js 22 or later.

```bash
node keycloak/ask-as.mjs ines@halden.example /api/documents
node keycloak/ask-as.mjs leo@brygga.example /api/documents
node keycloak/ask-as.mjs mira@halden.example /api/admin/documents
```

Ask a question. The search and the answer arrive as events, one after the other, and the interface draws them as they come:

```bash
node keycloak/ask-as.mjs ines@halden.example /api/questions POST '{"question":"How often are the car deck sprinklers tested?"}'
```

For a question that asks for several things, add `"mode":"research"`. The `steps` events show what is searched, and a step that ends with `nothing` is a gap.

Without a key for Claude, the answer is the best passages, word for word. For written answers, put `ANTHROPIC_API_KEY=…` into a file named `.env` next to `compose.yaml`. Git ignores that file. Keys come from the [Claude Console](https://platform.claude.com/), and we expect a question to cost one or two cents.

At the first start the invented documents in [`demo/files`](demo/files) are uploaded and read, which takes a few seconds. Then Ines gets five documents. Leo, in the other organisation, gets two different ones. Mira, the administrator, gets the titles of all eight in her organisation, but `/api/documents` gives her only the three she may read.

Add a document of your own. `groupIds` says who may open it, and Tomas's groups are in `/api/me`:

```bash
node keycloak/ask-as.mjs tomas@halden.example /api/me
node keycloak/ask-as.mjs tomas@halden.example /api/documents POST @my.pdf groupIds=<group id>
node keycloak/ask-as.mjs tomas@halden.example /api/jobs/<job id>
node keycloak/ask-as.mjs tomas@halden.example /api/documents/<document id>/pages/1
```

`node keycloak/check.mjs` signs in as seven people, asks questions, adds and deletes a document, and checks that the walls hold.

### Work on the interface

```bash
docker compose stop web
cd web
npm install
npm run dev:keycloak
```

This serves the real interface on the same address and passes `/api` on to the API. The types of the API are generated from [its contract](docs/api/openapi.yaml) with `npm run types`.

Keycloak's own console is at http://localhost:8081, with `admin` and `admin`. These passwords are public, so use this setup on your own computer only.

## Try it without Docker

```bash
cd web
npm install
npm run dev
```

This is the demo of every screen, with its own small search engine and invented answers. It calls no server. The sign-in is simulated: pick a person, no password. The account menu in the top corner switches between them. Things to try:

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
cd web && npm run e2e     # needs Chrome, and everything started with Docker
```

Search has a test of its own kind: [180 questions](evaluation/README.md), a report, and a limit it may not fall below. Answers have one too, which calls the real model and [runs only when somebody starts it](evaluation/README.md#answers-from-the-real-model).

The API tests run on a real PostgreSQL and a real file store, with the real embedding model. Every demo file is read and compared with the text it was made from. Some of them skip the application and send SQL that a bug could send, to show that [the database alone](docs/07-security.md#how-a-permission-is-enforced) keeps the rows apart.

In the web app, `npm test` checks retrieval, refusals, citations, research, follow-ups, version comparison, roles and the separation of organisations. `npm run build` writes the whole demo to one HTML file.

`npm run e2e` opens the real interface in a browser. It compares where the yellow mark is drawn with the position stored for the passage, at seven widths from 320 to 1920 pixels. It also cuts the connection in the middle of an answer, lets a sign-in expire, and compares two versions of a document. If Chrome is somewhere unusual, set `CHROME_PATH`.

## What is real and what is not

There are two ways to run it. **With Docker** you get the real one. **Without Docker** you get a demo that runs in the browser alone.

| Part | With Docker | Without |
| --- | --- | --- |
| Sign-in | Real: Keycloak, passwords, sessions, invitations by e-mail | Simulated |
| People, roles, groups, organisations, log | Real, in PostgreSQL with row-level security | In memory. Reloading the page resets them |
| Asking, reading, follow-ups, history, comparing versions | Real screens on the real API | The same screens on invented data |
| People, documents, review, log, settings, quality | In the API, as far as phases 1 to 5 go. **No screens before phase 7** | All screens work, in memory |
| Pages | The PDF itself. Word and Markdown get a PDF copy to read | Drawn by the page |
| Search | Two searches, a merge and a re-ranking model. Embeddings from a local English model | A small stand-in. Meaning is imitated with synonyms and letter patterns |
| Answers | From Claude, with a source for each claim. The best passages, word for word, without a key. Tested against a stand-in for Claude, **not yet measured with the real one** | Written by hand for seven questions. Others get the best passage, word for word |
| Research | A plan, at most six steps, clause references and gaps. Without a key, the question is divided by a rule and passages are quoted. [Not yet shown to beat one search](docs/08-evaluation.md#research) | Real searches, with a plan written by hand for two questions |
| Follow-ups | Rewritten by Claude. Without a key, the words the reader typed are searched as they are | Rewritten by hand for eight |
| Adding documents | PDF, Word and Markdown, through the API. Scans are refused, because there is no text recognition | Text and Markdown |
| Marking an answer as wrong | Stored. The screen that reviews it comes in phase 7 | Lands in the review screen |
| Cost | Counted from the tokens of each answer, with a monthly limit for each organisation | An estimate from list prices |
| Quality numbers | [Measured](docs/08-evaluation.md#results) on 180 questions | Show how the test works. The engine was tuned on the same 19 questions |

Halden Ferries, Brygga Boatyard and their documents are invented.

## Where it is going

Planned stack: Java 25, Spring Boot, Spring AI, PostgreSQL with pgvector, Keycloak, React and TypeScript.

| Phase | Result |
| --- | --- |
| **0. Design** | Prototype, sign-in and plan, ready for review |
| **1. Foundation** | Organisations, roles, row-level security, log, CI |
| **2. Ingestion** | PDF and DOCX files become passages with positions |
| **3. Retrieval** | Hybrid search, re-ranking and the quality gate |
| **4. Answers** | Cited claims from the model, or a refusal. Waiting for its measurement |
| **5. Research** | Several searches for one question. Waiting for its measurement |
| **6. Reader interface** | The reader side on the real API. Ready for review |
| 7. Administration | People, documents, review, log, settings, organisations |
| 8. Hardening | Threat tests, load tests, accessibility |
| 9. Launch | Public demo, video and article |

Read the [delivery plan](docs/09-delivery-plan.md), the [architecture](docs/03-architecture.md) or the [full documentation](docs/README.md).
