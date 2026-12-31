-- The log can be added to and read. Nothing the API can become may change or remove an entry.

grant insert on audit_event to app_log;
create policy own_name_only on audit_event for insert to app_log
  with check (actor_id = app_user_id() and org_id is not distinct from app_org());

-- Who did it is taken from the transaction. The caller cannot write somebody else's name.
create function audit_record(p_kind text, p_text text, p_result text, p_sources text[]) returns void
language sql volatile security definer set search_path = pg_catalog, public, pg_temp as $$
  insert into public.audit_event (org_id, actor_id, kind, text, result, sources)
  values (public.app_org(), public.app_user_id(), p_kind, p_text, p_result, coalesce(p_sources, '{}'))
$$;
alter function audit_record(text, text, text, text[]) owner to app_log;
grant execute on function audit_record(text, text, text, text[]) to app_reader;

-- An auditor sees all of their organisation. An administrator sees that a question was asked, not what
-- it was. The operator sees platform events. Everybody else sees nothing.
create view visible_log with (security_barrier) as
  select e.id, e.at, u.name as actor, e.kind, e.result,
    case when e.kind <> 'question' or seen.auditor then e.text end as text,
    case when e.kind <> 'question' or seen.auditor then e.sources else '{}' end as sources
  from (select app_has_role('auditor') as auditor, app_has_role('admin') as admin, app_has_role('operator') as operator) seen
  join audit_event e on (e.org_id = app_org() and (seen.auditor or seen.admin)) or (e.kind = 'platform' and seen.operator)
  join app_user u on u.id = e.actor_id;
alter view visible_log owner to app_definer;
grant select on visible_log to app_reader;
