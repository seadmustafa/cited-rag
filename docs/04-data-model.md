# 4. Data model

## Entities

```mermaid
erDiagram
  ORGANISATION ||--o{ APP_USER : employs
  ORGANISATION ||--o{ READER_GROUP : has
  ORGANISATION ||--o{ DOCUMENT : keeps
  ORGANISATION ||--o{ USAGE_MONTH : spends
  ORGANISATION ||--o{ USAGE_RESERVATION : "sets aside"
  ORGANISATION ||--|| SEARCH_SETTINGS : uses
  APP_USER ||--o{ USER_ROLE : holds
  APP_USER ||--o{ DOCUMENT : owns
  APP_USER ||--o{ AUDIT_EVENT : causes
  QUESTION_RUN ||--o{ RESEARCH_STEP : "may have"
  QUESTION_RUN ||--o| REVIEW_ITEM : "may need"
  REVIEW_ITEM ||--o| TEST_QUESTION : becomes
  APP_USER ||--o{ GROUP_MEMBER : "belongs to"
  READER_GROUP ||--o{ GROUP_MEMBER : has
  READER_GROUP ||--o{ DOCUMENT_GRANT : "is granted"
  DOCUMENT ||--o{ DOCUMENT_GRANT : "is opened by"
  DOCUMENT ||--|{ DOCUMENT_VERSION : has
  DOCUMENT_VERSION ||--|{ PAGE : has
  APP_USER ||--o{ INGESTION_JOB : uploads
  INGESTION_JOB |o..o| DOCUMENT_VERSION : "becomes"
  PAGE ||--|{ PASSAGE : has
  PASSAGE ||--|{ PASSAGE_BOX : "is drawn at"
  APP_USER ||--o{ QUESTION_RUN : asks
  QUESTION_RUN |o--o{ QUESTION_RUN : "is followed by"
  QUESTION_RUN ||--o{ RUN_HIT : ranked
  QUESTION_RUN ||--o{ CLAIM : answered
  PASSAGE ||--o{ RUN_HIT : "appears in"
  CLAIM ||--|{ CLAIM_SOURCE : "rests on"
  PASSAGE |o--o{ CLAIM_SOURCE : supports

  ORGANISATION {
    uuid id PK
    text alias UK "its name in Keycloak"
    text name
    boolean active
    numeric monthly_limit
  }
  READER_GROUP {
    uuid id PK
    uuid org_id FK
    text name
    boolean everyone "where a new person starts"
  }
  APP_USER {
    uuid id PK
    uuid org_id FK "empty for the operator"
    text subject UK "from Keycloak, empty until the first sign-in"
    text email "matched once, when an invitation is accepted"
    text status "invited, active, suspended"
  }
  USER_ROLE {
    uuid user_id FK
    text role "owner, auditor, admin, operator"
  }
  AUDIT_EVENT {
    bigint id PK
    uuid org_id FK
    uuid actor_id FK
    text kind
    text text
    text result
    text[] sources "names, not links"
    uuid run_id "to empty the words when the question is deleted"
    timestamptz at
  }
  REVIEW_ITEM {
    uuid id PK
    uuid run_id FK
    text why "refused, rated wrong, source replaced"
  }
  TEST_QUESTION {
    uuid id PK
    uuid org_id FK
    text question
    uuid expected_passage_id FK "empty means refuse"
  }
  DOCUMENT {
    uuid id PK
    uuid org_id FK
    uuid owner_id FK
    text title
    uuid current_version_id FK
    timestamptz archived_at
  }
  DOCUMENT_VERSION {
    uuid id PK
    uuid document_id FK
    int number
    text sha256
    text file_name
    text media_type
    text storage_key
    text reading_key "a PDF we made, for files without pages"
    text embedding_model
  }
  INGESTION_JOB {
    uuid id PK
    uuid owner_id FK
    uuid document_id "reserved until the document exists"
    text status "waiting, processing, ready, failed"
    text reason
    uuid[] group_ids
    int attempts
  }
  FILE_REMOVAL {
    text storage_key PK
    int attempts
  }
  PAGE {
    uuid id PK
    uuid version_id FK
    int number
    int width
    int height
  }
  PASSAGE {
    uuid id PK
    uuid document_id FK
    uuid page_id FK
    int position
    text heading_path
    text body
    text kind "text, table"
    boolean suspicious
    vector embedding "384 dimensions"
    tsvector words
  }
  PASSAGE_BOX {
    uuid passage_id FK
    real x
    real y
    real w
    real h
  }
  DOCUMENT_GRANT {
    uuid document_id FK
    uuid group_id FK
  }
  QUESTION_RUN {
    uuid id PK
    uuid user_id FK
    uuid follows_id FK "an earlier question of the same reader"
    text question
    text searched_as "set when a follow-up was rewritten"
    text outcome "answered, quoted, refused, stopped, failed"
    text because "why it was quoted: unavailable, limit"
    text config_hash
    numeric cost
    text mode "quick, research"
    timestamptz marked_wrong_at
  }
  RUN_HIT {
    uuid run_id FK
    uuid passage_id FK
    int research_step "0 with one search"
    text step "meaning, words, merged, reranked"
    int rank
    real score
  }
  CLAIM {
    uuid run_id FK
    int position
    int research_step "0 with one search"
    text mode "written, quoted"
    text body "empty when a document behind it is deleted"
  }
  RESEARCH_STEP {
    uuid run_id FK
    int number "1 to 6"
    text question "the reader's words, or: Read clause 5"
    text because "which clause led to it"
    text state "found, quoted, nothing"
  }
  CLAIM_SOURCE {
    uuid run_id FK
    int position
    uuid passage_id FK "empty when the document is deleted"
    text source "title, page and version"
  }
  USAGE_RESERVATION {
    uuid id PK
    uuid org_id FK
    numeric cost "the most a call can cost"
  }
```

The diagram leaves out `org_id` where it can be reached through a parent. In the database every table below has it, so each policy is a plain comparison.

Seven choices to notice:

- **`PASSAGE_BOX`** stores where a passage sits on its page. The yellow stroke needs a place to land, so position is saved during ingestion, not guessed later.
- **`DOCUMENT_VERSION`** means a new upload never breaks an old citation. Search uses the current version. Old claims keep pointing to the version they came from.
- **`INGESTION_JOB`** carries everything about an upload until all of it is ready. A version has no status, because an unfinished one does not exist.
- **`reading_key`** is for Word and Markdown, which have no fixed pages. We set such a file as a PDF, so its passages have a place like any other.
- **`TEST_QUESTION`** points at a passage of one version. When that version is replaced, the question returns to review instead of silently passing or failing.
- **`subject`** joins a person to their Keycloak account. The e-mail is used once, to match an accepted invitation, because an e-mail can later change hands. Roles and groups are never copied from a token after that.
- **`config_hash`** ties each answer to the exact prompt, models and settings that produced it.

## Core tables

```sql
create extension if not exists vector;

create table passage (
  id           uuid primary key,
  org_id       uuid not null,
  document_id  uuid not null,
  page_id      uuid not null,
  position     int  not null,
  heading_path text not null default '',
  body         text not null,
  kind         text not null check (kind in ('text', 'table')),
  suspicious   boolean not null default false,
  embedding    vector(384) not null,
  words        tsvector generated always as (
                 setweight(to_tsvector('english', heading_path), 'A') ||
                 setweight(to_tsvector('english', body), 'B')
               ) stored,
  unique (page_id, position),
  foreign key (page_id, document_id, org_id) references page (id, document_id, org_id) on delete cascade
);

create index passage_words_idx on passage using gin (words);
create index passage_document_idx on passage (document_id);
```

There is no vector index at first. An exact scan is simple, always finds the true nearest rows, and is fast enough for a small collection. The HNSW index is added when a measurement shows it is needed. Filters are applied after an approximate index scan, so a reader with few permissions could get [too few results](https://docs.pgedge.com/pgvector/v0-8-5/iterative-index-scans/). When the index arrives, iterative scans are turned on with it:

```sql
create index passage_embedding_idx on passage using hnsw (embedding vector_cosine_ops);
set local hnsw.iterative_scan = strict_order;
```

## Permissions in the database

The full text is in [`V1__tables.sql`](../api/src/main/resources/db/migration/V1__tables.sql) and [`V2__permissions.sql`](../api/src/main/resources/db/migration/V2__permissions.sql). This is the shape of it.

First, a grant across organisations cannot be stored. The foreign keys carry the organisation with them:

```sql
create table document_grant (
  org_id      uuid not null,
  document_id uuid not null,
  group_id    uuid not null,
  primary key (document_id, group_id),
  foreign key (document_id, org_id) references document (id, org_id) on delete cascade,
  foreign key (group_id, org_id)    references reader_group (id, org_id) on delete cascade
);
```

Then every row is filtered by organisation first, and by group or ownership second:

```sql
create policy same_org on document as restrictive for all to app_reader
using (org_id is not distinct from (select app_org()) and (select app_active()));

create policy readable on document for select to app_reader
using (
  owner_id = (select app_user_id())
  or exists (
    select 1
    from document_grant g
    join group_member m on m.group_id = g.group_id
    where g.document_id = document.id
      and m.user_id = (select app_user_id())
  )
);

-- The subquery on document is itself filtered by the policies above.
create policy readable on passage for select to app_reader
using (exists (select 1 from document d where d.id = document_id));
```

A *restrictive* policy must hold in addition to the others. Adding a generous policy later cannot open a path between organisations. `app_active()` is true only when the person exists, belongs to that organisation, and neither is suspended. The `(select …)` around each function makes PostgreSQL work it out once for a query, not once for a row.

**Changes have policies too.** Only an administrator can add a role or a membership, and never to themselves. Only the owner of a document can grant it. The same rules exist in Java, where they can explain a refusal. The database holds if that check is ever forgotten. Administrator and auditor are kept apart by a unique index.

### Five database roles

| Role | Can | Used by |
| --- | --- | --- |
| Owner of the tables | Everything | Migrations, at start |
| `app_reader` | What the policies allow. Owns nothing, cannot bypass them | The API, for every request |
| `app_ingest` | Write documents and passages in the organisation of its job. Cannot see people, change grants or delete a document | The worker |
| `app_definer` | Look past row security. Nobody can sign in as it | A few functions and views with a fixed, narrow answer |
| `app_log` | Add a log entry, and empty the words of a question its reader has deleted. Nobody can sign in as it | Two functions, `audit_record` and `audit_question`, and the trigger `forget_question` |

Each request opens a transaction, finds the person, and sets `app.user_id` and `app.org_id` for that transaction only. A pooled connection cannot carry one person's rights to the next. If a setting is missing, nothing matches and the search is empty.

Finding the person comes before there is an organisation to filter by. Three functions, `sign_in_find`, `sign_in_link` and `sign_in_create`, do only that.

Administrators need titles and status for documents they cannot read. They get them from the view `admin_document`, with exactly those columns, not from a wider policy on `document` or `passage`. The view `platform_organisation` gives the operator numbers, and `visible_log` hides the text of questions from administrators.

A log entry takes its author from the transaction, so no caller can write somebody else's name. No role used by the API can update or delete an entry.

**What this does not stop.** The API tells the database who is asking. Code that runs inside the API can name another person, so the settings protect against forgotten filters and wrong queries, not against someone who controls the API.

`page`, `passage_box` and `document_version` follow the same pattern. `question_run`, `run_hit` and `claim` belong to the person who asked.

## How long things are kept

| Data | Kept | Reason |
| --- | --- | --- |
| Original files and versions | Until the document is deleted | Citations point to them |
| Questions and claims | 90 days, or until the reader deletes them | History and debugging |
| Ranking details | 30 days | Only useful for debugging |
| Log entries | 2 years, set by each organisation | Audit. If a reader deletes a question, its text goes and the entry stays |
| Token counts | 13 months | Limits, and comparison with last year |
| Evaluation results | Always | They show quality over time |

Passwords and sessions are not here. They stay in Keycloak's own database.

### Deleting a document

One transaction removes the document, its versions, pages, passages and grants, and writes the log entry. In the same transaction:

- claims that used it lose their text and keep the title, page and version, so an old question still shows that it had a source;
- test questions that expected one of its passages return to review;
- the original files are marked for removal in `file_removal`, and the worker deletes them within seconds. If it fails, it tries again.

Uploads of the document leave the job list too. The first two points come with the tables for claims and test questions, in phases 3 and 4.

Backups still hold the document until they expire. The interface does not promise more than that.
