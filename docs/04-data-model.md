# 4. Data model

## Entities

```mermaid
erDiagram
  ORGANISATION ||--o{ APP_USER : employs
  ORGANISATION ||--o{ READER_GROUP : has
  ORGANISATION ||--o{ DOCUMENT : keeps
  ORGANISATION ||--o{ USAGE_MONTH : spends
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
  DOCUMENT_VERSION ||--o| INGESTION_JOB : "created by"
  PAGE ||--|{ PASSAGE : has
  PASSAGE ||--|{ PASSAGE_BOX : "is drawn at"
  APP_USER ||--o{ QUESTION_RUN : asks
  QUESTION_RUN |o--o{ QUESTION_RUN : "is followed by"
  QUESTION_RUN ||--o{ RUN_HIT : ranked
  QUESTION_RUN ||--o{ CLAIM : answered
  PASSAGE ||--o{ RUN_HIT : "appears in"
  PASSAGE ||--o{ CLAIM : supports

  ORGANISATION {
    uuid id PK
    text name
    boolean active
    numeric monthly_limit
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
    jsonb detail
    timestamptz at
  }
  RESEARCH_STEP {
    uuid run_id FK
    int position
    text question
    text because
    text state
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
    text storage_key
    text status "processing, ready, failed"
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
    text outcome "answered, quoted, refused, failed"
    text config_hash
  }
  RUN_HIT {
    uuid run_id FK
    uuid passage_id FK
    text stage "meaning, words, merged, reranked"
    int rank
    real score
  }
  CLAIM {
    uuid run_id FK
    int position
    text body
    uuid passage_id FK "empty when the document is deleted"
    text source "title, page and version"
  }
```

The diagram leaves out `org_id` where it can be reached through a parent. In the database every table below has it, so each policy is a plain comparison.

Five choices to notice:

- **`PASSAGE_BOX`** stores where a passage sits on its page. The yellow stroke needs a place to land, so position is saved during ingestion, not guessed later.
- **`DOCUMENT_VERSION`** means a new upload never breaks an old citation. Search uses the current version. Old claims keep pointing to the version they came from.
- **`TEST_QUESTION`** points at a passage of one version. When that version is replaced, the question returns to review instead of silently passing or failing.
- **`subject`** joins a person to their Keycloak account. The e-mail is used once, to match an accepted invitation, because an e-mail can later change hands. Roles and groups are never copied from a token after that.
- **`config_hash`** ties each answer to the exact prompt, models and settings that produced it.

## Core tables

```sql
create extension if not exists vector;

create table passage (
  id           uuid primary key,
  org_id       uuid not null references organisation(id),
  document_id  uuid not null references document(id) on delete cascade,
  page_id      uuid not null references page(id) on delete cascade,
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
  unique (page_id, position)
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
create function app_org() returns uuid language sql stable
  return nullif(current_setting('app.org_id', true), '')::uuid;
create function app_user_id() returns uuid language sql stable
  return nullif(current_setting('app.user_id', true), '')::uuid;

alter table document enable row level security;
alter table document force  row level security;
alter table passage  enable row level security;
alter table passage  force  row level security;

create policy same_org on document as restrictive for all to app_reader
using (org_id = app_org());
create policy same_org on passage as restrictive for all to app_reader
using (org_id = app_org());

create policy readable on document for select to app_reader
using (
  owner_id = app_user_id()
  or exists (
    select 1
    from document_grant g
    join group_member m on m.group_id = g.group_id
    where g.document_id = document.id
      and m.user_id = app_user_id()
  )
);

-- The subquery on document is itself filtered by the policies above.
create policy readable on passage for select to app_reader
using (exists (select 1 from document d where d.id = passage.document_id));
```

A *restrictive* policy must hold in addition to the others. Adding a generous policy later cannot open a path between organisations.

The API connects as `app_reader`, which owns no tables and cannot bypass row security. Each request opens a transaction, checks that the person and the organisation are active, and sets `app.user_id` and `app.org_id` for that transaction only. A pooled connection cannot carry one person's rights to the next. If a setting is missing, nothing matches and the search is empty.

Administrators need titles and status for documents they cannot read. They get them from a view with exactly those columns, not from a wider policy on `document` or `passage`.

The log has its own role with permission to insert and nothing else. No role used by the API can update or delete an entry.

`page`, `passage_box`, `document_version`, `question_run`, `run_hit` and `claim` follow the same pattern. Ingestion uses a separate role with write access.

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
- the original files are marked for removal, and a job deletes them. If it fails, it tries again.

Backups still hold the document until they expire. The interface does not promise more than that.
