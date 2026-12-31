-- Roles belong to the whole server, not to one database, so they are kept in step on every start.
do $$
begin
  -- The API signs in as this one.
  if not exists (select from pg_roles where rolname = 'app_reader') then create role app_reader; end if;
  -- Owns the few functions and views that look past row security. Nobody can sign in as it.
  if not exists (select from pg_roles where rolname = 'app_definer') then create role app_definer; end if;
  -- The worker that reads files signs in as this one. It writes documents and cannot touch people.
  if not exists (select from pg_roles where rolname = 'app_ingest') then create role app_ingest; end if;
  -- Can add to the log and do nothing else. Nobody can sign in as it.
  if not exists (select from pg_roles where rolname = 'app_log') then create role app_log; end if;
end $$;

alter role app_reader  login   nosuperuser nobypassrls nocreatedb nocreaterole noinherit password '${reader_password}';
alter role app_ingest  login   nosuperuser nobypassrls nocreatedb nocreaterole noinherit password '${ingest_password}';
alter role app_definer nologin nosuperuser bypassrls   nocreatedb nocreaterole noinherit;
alter role app_log     nologin nosuperuser nobypassrls nocreatedb nocreaterole noinherit;
