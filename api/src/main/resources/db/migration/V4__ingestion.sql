-- From an uploaded file to passages. A document appears in the tables only when all of it is ready,
-- so a version needs no status. The job has one.

drop view admin_document;
alter table document_version
  drop column status, drop column reason,
  add column file_name text not null default '',
  add column media_type text not null default '',
  add column reading_key text,                        -- the PDF we made of a file that has no fixed pages
  add column embedding_model text not null default '';

create table ingestion_job (
  id           uuid primary key default uuidv7(),
  org_id       uuid not null,
  owner_id     uuid not null,
  document_id  uuid not null,                         -- of a new document this is only reserved, so no foreign key
  new_document boolean not null,
  title        text not null,
  file_name    text not null,
  media_type   text not null,
  sha256       text not null,
  storage_key  text not null,
  group_ids    uuid[] not null,
  status       text not null default 'waiting' check (status in ('waiting', 'processing', 'ready', 'failed')),
  reason       text,
  attempts     int not null default 0,
  created_at   timestamptz not null default clock_timestamp(),
  next_try_at  timestamptz not null default clock_timestamp(),
  started_at   timestamptz,
  finished_at  timestamptz,
  foreign key (owner_id, org_id) references app_user (id, org_id)
);
create index ingestion_job_open_idx on ingestion_job (created_at) where status in ('waiting', 'processing');
create index ingestion_job_document_idx on ingestion_job (document_id);
create index ingestion_job_owner_idx on ingestion_job (owner_id);

-- Files to delete from the store. Written in the same transaction as the reason, and tried until it works.
create table file_removal (
  storage_key text primary key,
  asked_at    timestamptz not null default now(),
  attempts    int not null default 0
);

alter table ingestion_job enable row level security;
alter table ingestion_job force  row level security;
alter table file_removal  enable row level security;
alter table file_removal  force  row level security;

---------------------------------------------------------------- the person who uploads

grant select, insert on ingestion_job to app_reader;
create policy same_org on ingestion_job as restrictive for all to app_reader
  using (org_id is not distinct from (select app_org()) and (select app_active()));
create policy own on ingestion_job for select to app_reader using (owner_id = (select app_user_id()));
create policy owner_adds on ingestion_job for insert to app_reader
  with check ((select app_has_role('owner')) and owner_id = (select app_user_id()) and status = 'waiting'
    and (new_document or app_owns(document_id)));

grant delete on document to app_reader;
create policy its_owner_deletes on document for delete to app_reader
  using ((select app_has_role('owner')) and owner_id = (select app_user_id()));

-- How many people can open a document, for its owner. The owner cannot list them.
create function app_document_people(document uuid) returns bigint language sql stable security definer set search_path = pg_catalog, public, pg_temp as $$
  select count(*) from public.app_user u join public.document d on d.id = document and d.org_id = u.org_id
  where public.app_owns(document) and u.status = 'active'
    and (u.id = d.owner_id or exists (
      select 1 from public.document_grant g join public.group_member m on m.group_id = g.group_id
      where g.document_id = d.id and m.user_id = u.id))
$$;
alter function app_document_people(uuid) owner to app_definer;
grant execute on function app_owns(uuid) to app_definer;
grant execute on function app_document_people(uuid) to app_reader;

---------------------------------------------------------------- the worker

grant usage on schema public to app_ingest;
grant select, insert, update on ingestion_job to app_ingest;
grant select, insert, update, delete on file_removal to app_ingest;
grant select, insert on document, document_version, page, passage, passage_box, document_grant to app_ingest;
grant update (current_version_id) on document to app_ingest;
grant select on reader_group to app_ingest;
grant execute on function app_org(), app_user_id(), app_has_role(text), audit_record(text, text, text, text[]) to app_ingest;

-- It has to see all jobs to pick one. From then on it works inside the organisation of that job.
create policy worker on ingestion_job for all to app_ingest using (true) with check (true);
create policy worker on file_removal for all to app_ingest using (true) with check (true);
do $$
declare t text;
begin
  foreach t in array array['document', 'document_version', 'page', 'passage', 'passage_box', 'document_grant', 'reader_group'] loop
    execute format('create policy worker on %I for all to app_ingest using (org_id = (select app_org())) with check (org_id = (select app_org()))', t);
  end loop;
end $$;

---------------------------------------------------------------- what a deletion takes along

create function forget_files() returns trigger language plpgsql security definer set search_path = pg_catalog, public, pg_temp as $$
begin
  insert into public.file_removal (storage_key) select k from unnest(array[old.storage_key, old.reading_key]) k where k is not null on conflict do nothing;
  return null;
end $$;
create function forget_jobs() returns trigger language plpgsql security definer set search_path = pg_catalog, public, pg_temp as $$
begin
  delete from public.ingestion_job j where j.document_id = old.id and j.status in ('ready', 'failed');
  return null;
end $$;
grant select, delete on ingestion_job to app_definer;
grant select, insert on file_removal to app_definer;
alter function forget_files() owner to app_definer;
alter function forget_jobs() owner to app_definer;
create trigger forget_files after delete on document_version for each row execute function forget_files();
create trigger forget_jobs after delete on document for each row execute function forget_jobs();

---------------------------------------------------------------- titles and status for administrators

create view admin_document with (security_barrier) as
  select all_of_them.* from (
    select d.id, d.org_id, d.title, d.owner_id, 'ready' as status, null as reason from document d where d.archived_at is null
    union all
    select j.id, j.org_id, j.title, j.owner_id, case j.status when 'failed' then 'failed' else 'processing' end, j.reason
    from ingestion_job j where j.status <> 'ready'
  ) all_of_them
  where org_id = app_org() and app_has_role('admin');
alter view admin_document owner to app_definer;
grant select on admin_document to app_reader;
