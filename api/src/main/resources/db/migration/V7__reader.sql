-- What readers can do with their own questions: find them again, mark an answer as wrong, and delete them.

alter table question_run add column marked_wrong_at timestamptz;
grant update (marked_wrong_at) on question_run to app_reader;
-- The policy "own" from V5 also decides who may delete.
grant delete on question_run to app_reader;

-- The log says that something was asked, when, and from which pages. Once the reader deletes the question, its
-- words go from here too. This is the only change to an entry that exists, and it happens by itself.
alter table audit_event add column run_id uuid;
create index audit_event_run_idx on audit_event (run_id) where run_id is not null;

create function audit_question(p_run uuid, p_result text, p_sources text[]) returns void
language sql volatile security definer set search_path = pg_catalog, public, pg_temp as $$
  insert into public.audit_event (org_id, actor_id, kind, text, result, sources, run_id)
  select public.app_org(), public.app_user_id(), 'question', r.question, p_result, coalesce(p_sources, '{}'), r.id
  from public.question_run r where r.id = p_run and r.user_id = public.app_user_id()
$$;
grant select (id, user_id, question) on question_run to app_log;
create policy log_reads on question_run for select to app_log using (user_id = app_user_id());
alter function audit_question(uuid, text, text[]) owner to app_log;
grant execute on function audit_question(uuid, text, text[]) to app_reader;

create function forget_question() returns trigger language plpgsql security definer set search_path = pg_catalog, public, pg_temp as $$
begin
  update public.audit_event set text = null where run_id = old.id;
  return null;
end $$;
grant select (run_id), update (text) on audit_event to app_log;
create policy forgotten_question on audit_event for select to app_log using (run_id is not null);
create policy forget_question on audit_event for update to app_log using (run_id is not null) with check (text is null);
alter function forget_question() owner to app_log;
create trigger forget_question after delete on question_run for each row execute function forget_question();
