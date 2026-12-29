# 6. API

The draft contract is [`api/openapi.yaml`](api/openapi.yaml). This page explains the parts that need more than a schema.

## Endpoints

| Method and path | Purpose | Who |
| --- | --- | --- |
| `POST /api/questions` | Ask. Responds with an event stream | Reader |
| `GET /api/questions` | The reader's own history | Reader |
| `DELETE /api/questions/{id}` | Forget a question | Its reader |
| `GET /api/documents` | Documents the reader may open | Reader |
| `GET /api/documents/{id}/pages/{number}` | Page size and passages with positions | Reader with access |
| `GET /api/documents/{id}/file` | Original file | Reader with access |
| `POST /api/documents` | Upload with grants. Returns a job | Document owner |
| `GET /api/jobs/{id}` | Ingestion progress | Document owner |
| `PUT /api/documents/{id}/grants` | Replace the list of groups with access | Document owner |

A document the reader may not open gives `404`, the same as one that does not exist. A `403` would confirm that it is there.

## The event stream

`POST /api/questions` answers with `text/event-stream`. The browser reads it with `fetch`, because `EventSource` cannot send a body or an authorization header.

```mermaid
stateDiagram-v2
  direction LR
  [*] --> scope
  scope --> meaning
  meaning --> words
  words --> merged
  merged --> reranked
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

event: meaning
data: {"hits":[{"passageId":"…","rank":1,"score":0.83}]}

event: reranked
data: {"hits":[…],"kept":["…","…"]}

event: claim
data: {"position":1,"text":"Every seven days, one zone at a time.","passageIds":["…"],"mode":"written"}

event: done
data: {"outcome":"answered","tookMs":2140}
```

Rules for the client:

- Ignore event names it does not know, so the server can add some.
- Keep the claims already shown if the connection drops. Asking again starts a new run.
- `scope` carries only what the reader can open. The number of withheld pages is never sent. The prototype shows it because it is a demo.

### Changes from the prototype

The prototype defines its events in [`web/src/engine/types.ts`](../web/src/engine/types.ts). Two things change when the real API arrives:

| Prototype | API |
| --- | --- |
| One `answer` event with all claims | One `claim` event for each claim, as it is ready |
| `passageId`, one source for a claim | `passageIds`, one or more |

The interface talks to a `RagClient`. Phase 5 adds an HTTP version of it next to the local one, so the demo keeps working without a server.

## Errors

Errors use the standard problem format (RFC 9457).

| Status | When |
| --- | --- |
| `400` | Question empty or over 300 characters |
| `401` | No valid token |
| `404` | Not there, or not yours to see |
| `409` | The same file is already being processed |
| `413`, `415` | File too large, or a type that is not supported |
| `429` | Too many questions. Includes `Retry-After` |
| `503` | Database unavailable |

A failing model is not an error status. The stream has already started, and the reader gets quoted passages instead.
