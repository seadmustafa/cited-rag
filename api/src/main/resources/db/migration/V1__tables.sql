create extension if not exists vector;

-- Every table has org_id, also where a parent already has it. Policies stay plain comparisons,
-- and foreign keys carry the organisation, so a row that joins two organisations cannot be stored.

create table organisation (
  id            uuid primary key default uuidv7(),
  alias         text not null unique,                 -- its name in Keycloak, never shown
  name          text not null check (length(name) between 1 and 60),
  active        boolean not null default true,
  monthly_limit numeric(10, 2) not null check (monthly_limit >= 0)
);

create table app_user (
  id         uuid primary key default uuidv7(),
  org_id     uuid references organisation (id),       -- empty for the platform operator
  subject    text unique,                             -- from Keycloak, empty until the first sign-in
  email      text not null,
  name       text not null,
  job        text not null default '',
  status     text not null check (status in ('invited', 'active', 'suspended')),
  created_at timestamptz not null default now(),
  unique (id, org_id)
);
create unique index app_user_email_idx on app_user (lower(email));
create index app_user_org_idx on app_user (org_id);

create table user_role (
  user_id uuid not null references app_user (id) on delete cascade,
  org_id  uuid,
  role    text not null check (role in ('owner', 'auditor', 'admin', 'operator')),
  primary key (user_id, role),
  foreign key (user_id, org_id) references app_user (id, org_id) on delete cascade,
  -- The operator belongs to no organisation, and nobody in an organisation is an operator.
  check ((role = 'operator') = (org_id is null))
);
-- One person cannot be both administrator and auditor.
create unique index user_role_separate_idx on user_role (user_id) where role in ('admin', 'auditor');

create table reader_group (
  id       uuid primary key default uuidv7(),
  org_id   uuid not null references organisation (id),
  name     text not null,
  everyone boolean not null default false,            -- the group a new person starts in
  unique (id, org_id),
  unique (org_id, name)
);
create unique index reader_group_everyone_idx on reader_group (org_id) where everyone;

create table group_member (
  org_id   uuid not null,
  group_id uuid not null,
  user_id  uuid not null,
  primary key (user_id, group_id),
  foreign key (group_id, org_id) references reader_group (id, org_id) on delete cascade,
  foreign key (user_id, org_id)  references app_user (id, org_id) on delete cascade
);
create index group_member_group_idx on group_member (group_id);

create table document (
  id                 uuid primary key default uuidv7(),
  org_id             uuid not null references organisation (id),
  owner_id           uuid not null,
  title              text not null,
  current_version_id uuid,
  archived_at        timestamptz,
  unique (id, org_id),
  foreign key (owner_id, org_id) references app_user (id, org_id)
);
create index document_org_idx on document (org_id);
create index document_owner_idx on document (owner_id);

create table document_version (
  id          uuid primary key default uuidv7(),
  org_id      uuid not null,
  document_id uuid not null,
  number      int  not null check (number >= 1),
  sha256      text not null,
  storage_key text not null,
  status      text not null check (status in ('processing', 'ready', 'failed')),
  reason      text,                                   -- set when it failed
  added_at    timestamptz not null default now(),
  unique (document_id, number),
  unique (id, document_id, org_id),
  foreign key (document_id, org_id) references document (id, org_id) on delete cascade
);
alter table document add foreign key (current_version_id, id, org_id)
  references document_version (id, document_id, org_id) deferrable initially deferred;

create table page (
  id          uuid primary key default uuidv7(),
  org_id      uuid not null,
  document_id uuid not null,
  version_id  uuid not null,
  number      int  not null check (number >= 1),
  width       int  not null,
  height      int  not null,
  unique (version_id, number),
  unique (id, document_id, org_id),
  foreign key (version_id, document_id, org_id) references document_version (id, document_id, org_id) on delete cascade
);
create index page_document_idx on page (document_id);

create table passage (
  id           uuid primary key default uuidv7(),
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
  unique (id, document_id, org_id),
  foreign key (page_id, document_id, org_id) references page (id, document_id, org_id) on delete cascade
);
create index passage_words_idx on passage using gin (words);
create index passage_document_idx on passage (document_id);

create table passage_box (
  org_id      uuid not null,
  document_id uuid not null,
  passage_id  uuid not null,
  position    int  not null,
  x real not null, y real not null, w real not null, h real not null,
  primary key (passage_id, position),
  foreign key (passage_id, document_id, org_id) references passage (id, document_id, org_id) on delete cascade
);

create table document_grant (
  org_id      uuid not null,
  document_id uuid not null,
  group_id    uuid not null,
  primary key (document_id, group_id),
  foreign key (document_id, org_id) references document (id, org_id) on delete cascade,
  foreign key (group_id, org_id)    references reader_group (id, org_id) on delete cascade
);
create index document_grant_group_idx on document_grant (group_id);

create table audit_event (
  id       bigint generated always as identity primary key,
  org_id   uuid references organisation (id),         -- empty for platform events
  actor_id uuid not null references app_user (id),
  kind     text not null check (kind in ('question', 'access', 'document', 'settings', 'platform')),
  text     text,
  result   text,
  sources  text[] not null default '{}',              -- names, so the log still makes sense after a deletion
  at       timestamptz not null default clock_timestamp()
);
create index audit_event_org_idx on audit_event (org_id, at desc);
