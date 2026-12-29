# 4. Data model

## Entities

```mermaid
erDiagram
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
  QUESTION_RUN ||--o{ RUN_HIT : ranked
  QUESTION_RUN ||--o{ CLAIM : answered
  PASSAGE ||--o{ RUN_HIT : "appears in"
  PASSAGE ||--o{ CLAIM : supports

  DOCUMENT {
    uuid id PK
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
    text question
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
    uuid passage_id FK
  }
```

Three choices to notice:

- **`PASSAGE_BOX`** stores where a passage sits on its page. The yellow stroke needs a place to land, so position is saved during ingestion, not guessed later.
- **`DOCUMENT_VERSION`** means a new upload never breaks an old citation. Search uses the current version. Old claims keep pointing to the version they came from.
- **`config_hash`** ties each answer to the exact prompt, models and settings that produced it.

## Core tables

```sql
create extension if not exists vector;

create table passage (
  id           uuid primary key,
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

```sql
alter table document enable row level security;
alter table document force  row level security;
alter table passage  enable row level security;
alter table passage  force  row level security;

create policy document_reader on document for select to app_reader
using (exists (
  select 1
  from document_grant g
  join group_member m on m.group_id = g.group_id
  where g.document_id = document.id
    and m.user_id = nullif(current_setting('app.user_id', true), '')::uuid
));

-- The subquery on document is itself filtered by the policy above.
create policy passage_reader on passage for select to app_reader
using (exists (select 1 from document d where d.id = passage.document_id));
```

The API connects as `app_reader`, which owns no tables and cannot bypass row security. Each request opens a transaction and runs `select set_config('app.user_id', ?, true)`. The setting ends with the transaction, so a pooled connection cannot carry one reader's rights to the next. If it is missing, the policy matches nothing and the search is empty.

`page`, `passage_box`, `document_version`, `question_run`, `run_hit` and `claim` follow the same pattern. Ingestion uses a separate role with write access.

## How long things are kept

| Data | Kept | Reason |
| --- | --- | --- |
| Original files and versions | Until the document is deleted | Citations point to them |
| Questions and claims | 90 days, or until the reader deletes them | History and debugging |
| Ranking details | 30 days | Only useful for debugging |
| Evaluation results | Always | They show quality over time |

Deleting a document removes its passages, and claims that used it show "source removed" instead of the text.
