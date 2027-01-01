# 6. API

The draft contract is [`api/openapi.yaml`](api/openapi.yaml). This page explains the parts that need more than a schema.

**Working since phase 1:** `/api/me`, `GET /api/documents`, `PUT /api/documents/{id}/grants`, `GET` and `PATCH` under `/api/admin/people`, `GET /api/admin/documents`, `/api/audit`, and `GET` and `PATCH` under `/api/platform/organisations`. The others arrive with their phases.

**Working since phase 2:** `POST /api/documents`, `/api/jobs/{id}`, `DELETE /api/documents/{id}`, and `pages`, `versions`, `file` and `impact` under it. In `impact`, `testQuestions` is always 0 before phase 3.

**Working since phase 4:** `POST /api/questions` in quick mode, with `follows`. `402` and `429` are not used yet: at its limit, an organisation always gets quotes.

**Working since phase 5:** `mode` set to `research`.

**Working since phase 6:** `GET /api/questions`, `DELETE /api/questions/{id}`, its `feedback`, `GET /api/documents/{id}/changes`, and `version` on `file`. A `passages` event in the stream. An answer marked as wrong is stored, and the review in phase 7 will read it.

## Endpoints

| Method and path | Purpose | Role |
| --- | --- | --- |
| `GET /api/me` | Who is signed in, with roles, groups and organisation | Anyone signed in |
| `POST /api/questions` | Ask, or follow up with `follows`, with `mode` set to `quick` or `research`. Responds with an event stream | Reader |
| `GET /api/questions` | The reader's own history, with the pages each answer used | Reader |
| `DELETE /api/questions/{id}` | Forget a question | Its reader |
| `POST /api/questions/{id}/feedback` | Mark an answer as wrong | Its reader |
| `GET /api/documents` | Documents the reader may open | Reader |
| `GET /api/documents/{id}/pages/{number}` | Page size and passages with positions | Reader with access |
| `GET /api/documents/{id}/versions` | Its versions | Reader with access |
| `GET /api/documents/{id}/changes` | Two versions compared, passage by passage | Reader with access |
| `GET /api/documents/{id}/file` | Original file of the current version, or with `readingCopy=true` the PDF its positions belong to. Always a download | Reader with access |
| `POST /api/documents` | Upload a document with its groups, or a new version with `documentId`, which keeps the groups. Returns a job | Owner |
| `GET /api/jobs/{id}` | Ingestion progress, with the reason for a failure | Owner |
| `PUT /api/documents/{id}/grants` | Replace the list of groups with access | Its owner |
| `GET /api/documents/{id}/impact` | What deleting it would affect, in numbers | Its owner |
| `DELETE /api/documents/{id}` | Delete it with all its versions | Its owner |
| `GET /api/review` | Refused, wrong and outdated questions | Owner |
| `POST /api/review/{id}/settle` | Turn one into a test question | Owner |
| `GET /api/admin/people` | People with roles, groups and status | Administrator |
| `POST /api/admin/invitations` | Invite a person | Administrator |
| `POST /api/admin/people/{id}/invitation` | Send the invitation again | Administrator |
| `PATCH /api/admin/people/{id}` | Change roles, groups or status | Administrator |
| `GET /api/admin/people/{id}/access` | Document titles with the reason for each. No text | Administrator |
| `GET /api/admin/documents` | Titles, owners and status. No text | Administrator |
| `POST /api/admin/settings/trial` | Run the gate on settings without saving them | Administrator |
| `PUT /api/admin/settings` | Save settings. The server runs the gate again | Administrator |
| `GET /api/admin/usage` | Tokens and cost this month | Administrator |
| `GET /api/audit` | The log, with fields that depend on the role | Auditor, administrator |
| `GET /api/quality` | Latest evaluation results | Owner, auditor, administrator |
| `GET /api/platform/organisations` | Names, counts, limits and status | Operator |
| `POST /api/platform/organisations` | Create one with its first administrator | Operator |
| `PATCH /api/platform/organisations/{id}` | Change its limit, suspend or restore it | Operator |

No path contains an organisation, except for the operator. It always comes from the signed-in person, so there is nothing to tamper with.

There is no endpoint for signing in. Keycloak does that, and the API only accepts its access tokens. The API checks the signature, issuer, audience and expiry, then reads roles and groups from its own tables. See [Signing in](03-architecture.md#signing-in).

A document the reader may not open gives `404`, the same as one that does not exist. A `403` would confirm that it is there. `403` is used only for actions, never for documents.

## The event stream

`POST /api/questions` answers with `text/event-stream`. The browser reads it with `fetch`, because `EventSource` cannot send a body or an authorization header.

```mermaid
stateDiagram-v2
  direction LR
  [*] --> scope
  scope --> rewritten: follow-up
  rewritten --> meaning
  scope --> meaning
  meaning --> words
  words --> merged
  merged --> reranked
  scope --> steps
  steps --> meaning: each step
  claim --> steps: next step
  reranked --> claim
  reranked --> refusal
  claim --> claim
  claim --> done
  claim --> refusal
  refusal --> done
  done --> [*]
  note right of claim
    An error event can end
    the stream at any point
  end note
```

```text
event: scope
data: {"runId":"0199…","readablePages":14}

event: rewritten
data: {"question":"How soon is a refund paid?"}

event: passages
data: {"passages":[{"id":"…","documentId":"…","title":"MV Skarven Technical Manual","version":2,"page":3,"heading":"6.1 Car deck sprinklers"}]}

event: meaning
data: {"hits":[{"passageId":"…","rank":1,"score":0.83}]}

event: reranked
data: {"hits":[…],"kept":["…","…"]}

event: steps
data: {"steps":[{"id":1,"question":"What is the fee?","state":"found"},{"id":2,"question":"Read clause 5","because":"Clause 11 refers to it","state":"waiting"}]}

event: claim
data: {"position":1,"text":"Every seven days, one zone at a time.","passageIds":["…"],"mode":"written"}

event: done
data: {"outcome":"answered","tookMs":2140}
```

When passages are quoted, `done` says why in `because`: `unavailable` if the model did not answer, `limit` if the organisation has used up its month.

The server also sends a comment line every second, which a client ignores. It is how the server notices that a reader has left.

The `rewritten` event appears only for a follow-up. To search for the reader's own words, send the question again without `follows`.

The `passages` event says where passages are. Each passage is announced once, before the first event that names it, so a client can light up a page without asking again. It can come between any two of the events in the diagram.

The `steps` event appears only in research. It carries the whole list each time, so a client never has to merge changes. The search events that follow belong to the step that is `searching`, and each claim names its `step`. At the end, a planned step with `nothing` is a gap. A step with a `because` came from a reference, and finding nothing there is no gap.

Rules for the client:

- Ignore event names it does not know, so the server can add some.
- Treat a few seconds without even a comment line as a lost connection.
- Keep the claims already shown if the connection drops. Asking again starts a new run.
- `scope` carries only what the reader can open. The number of withheld pages is never sent. The demo shows it because it is a demo.

### Two clients

The interface talks to a `RagClient`. The [HTTP version](../web/src/api/client.ts) reads this stream. The [local version](../web/src/engine/client.ts) gives the same events from a small engine in the page, so the demo works without a server. Everything above them is shared.

The demo's events carry one thing more: a `note`, which says how many pages were withheld and which passage looked like an instruction. The API never sends the first. The second is in `suspicious` on the passage.

## Errors

Errors use the standard problem format (RFC 9457).

| Status | When |
| --- | --- |
| `400` | Question empty or over 300 characters. An empty file, or a new document without a group |
| `401` | No valid token. The client starts a new sign-in |
| `402` | The organisation has reached its limit and quoting is turned off |
| `403` | A role is missing, or a rule forbids it, such as changing your own access. The reason is in `detail` |
| `404` | Not there, or not yours to see |
| `409` | You already have this file, or it is being processed |
| `422` | Settings that fail the gate, with the results |
| `413`, `415` | File too large, or a type that is not supported |
| `429` | Too many questions. Includes `Retry-After` |
| `503` | Database or file store unavailable |

A failing model is not an error status. The stream has already started, and the reader gets quoted passages instead.
