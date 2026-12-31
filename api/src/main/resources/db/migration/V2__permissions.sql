-- Who may see and change which row. The API sets two values at the start of each transaction,
-- app.user_id and app.org_id. Without them, or with a pair that does not belong together, nothing matches.

revoke all on schema public from public;
grant usage on schema public to app_reader, app_definer, app_log;
alter default privileges in schema public revoke execute on functions from public;
alter default privileges revoke execute on functions from public;

grant select on organisation, app_user, user_role, reader_group, group_member, document, document_version, page, document_grant, audit_event to app_definer;
grant insert on app_user, user_role, group_member to app_definer;
grant update (subject, name, status) on app_user to app_definer;

---------------------------------------------------------------- the current person

create function app_org() returns uuid language sql stable
  return nullif(current_setting('app.org_id', true), '')::uuid;
create function app_user_id() returns uuid language sql stable
  return nullif(current_setting('app.user_id', true), '')::uuid;

-- True when the person exists, belongs to the organisation, and neither is suspended.
create function app_active() returns boolean language sql stable security definer set search_path = pg_catalog, public, pg_temp as $$
  select exists (
    select 1 from public.app_user u left join public.organisation o on o.id = u.org_id
    where u.id = public.app_user_id() and u.org_id is not distinct from public.app_org()
      and u.status = 'active' and (u.org_id is null or o.active))
$$;
create function app_has_role(wanted text) returns boolean language sql stable security definer set search_path = pg_catalog, public, pg_temp as $$
  select public.app_active() and exists (select 1 from public.user_role r where r.user_id = public.app_user_id() and r.role = wanted)
$$;
create function app_owns(document uuid) returns boolean language sql stable security definer set search_path = pg_catalog, public, pg_temp as $$
  select exists (select 1 from public.document d where d.id = document and d.owner_id = public.app_user_id())
$$;
alter function app_active() owner to app_definer;
alter function app_has_role(text) owner to app_definer;
alter function app_owns(uuid) owner to app_definer;
grant execute on function app_org(), app_user_id() to app_reader, app_definer, app_log;
grant execute on function app_active() to app_reader, app_definer;
grant execute on function app_has_role(text), app_owns(uuid) to app_reader;

---------------------------------------------------------------- organisation first

-- Restrictive policies hold in addition to all others. A generous policy added later
-- cannot open a path between organisations.
do $$
declare t text;
begin
  foreach t in array array['organisation', 'app_user', 'user_role', 'reader_group', 'group_member', 'document',
                           'document_version', 'page', 'passage', 'passage_box', 'document_grant', 'audit_event'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
  end loop;
  foreach t in array array['app_user', 'user_role', 'reader_group', 'group_member', 'document',
                           'document_version', 'page', 'passage', 'passage_box', 'document_grant'] loop
    execute format('create policy same_org on %I as restrictive for all to app_reader
      using (org_id is not distinct from (select app_org()) and (select app_active()))', t);
  end loop;
end $$;

---------------------------------------------------------------- then what a person may read

grant select on organisation, app_user, user_role, reader_group, group_member, document, document_version, page, passage, passage_box, document_grant to app_reader;

create policy own_or_operator on organisation for select to app_reader
  using ((select app_active()) and (id = (select app_org()) or (select app_has_role('operator'))));
create policy self_or_admin on app_user for select to app_reader
  using (id = (select app_user_id()) or (select app_has_role('admin')));
create policy self_or_admin on user_role for select to app_reader
  using (user_id = (select app_user_id()) or (select app_has_role('admin')));
create policy self_or_admin on group_member for select to app_reader
  using (user_id = (select app_user_id()) or (select app_has_role('admin')));
create policy member_or_manager on reader_group for select to app_reader
  using ((select app_has_role('admin')) or (select app_has_role('owner'))
    or exists (select 1 from group_member m where m.group_id = reader_group.id and m.user_id = (select app_user_id())));
create policy member_owner_or_admin on document_grant for select to app_reader
  using ((select app_has_role('admin')) or app_owns(document_id)
    or exists (select 1 from group_member m where m.group_id = document_grant.group_id and m.user_id = (select app_user_id())));

-- A role is not mentioned here on purpose. No role opens a document.
create policy readable on document for select to app_reader
  using (owner_id = (select app_user_id())
    or exists (select 1 from document_grant g join group_member m on m.group_id = g.group_id
               where g.document_id = document.id and m.user_id = (select app_user_id())));

-- The subquery on document is itself filtered by the policies above.
create policy readable on document_version for select to app_reader using (exists (select 1 from document d where d.id = document_id));
create policy readable on page             for select to app_reader using (exists (select 1 from document d where d.id = document_id));
create policy readable on passage          for select to app_reader using (exists (select 1 from document d where d.id = document_id));
create policy readable on passage_box      for select to app_reader using (exists (select 1 from document d where d.id = document_id));

---------------------------------------------------------------- and what a person may change

-- The same rules as in Rules.java, which explains a refusal. These hold if that check is ever forgotten.
grant insert, delete on user_role, group_member, document_grant to app_reader;
grant update (status) on app_user to app_reader;
grant update (active, monthly_limit) on organisation to app_reader;

create policy admin_not_self on app_user for update to app_reader
  using ((select app_has_role('admin')) and id <> (select app_user_id()));
create policy admin_not_self_add on user_role for insert to app_reader
  with check ((select app_has_role('admin')) and user_id <> (select app_user_id()) and role <> 'operator');
create policy admin_not_self_remove on user_role for delete to app_reader
  using ((select app_has_role('admin')) and user_id <> (select app_user_id()));
create policy admin_not_self_add on group_member for insert to app_reader
  with check ((select app_has_role('admin')) and user_id <> (select app_user_id()));
create policy admin_not_self_remove on group_member for delete to app_reader
  using ((select app_has_role('admin')) and user_id <> (select app_user_id()));
create policy its_owner_adds on document_grant for insert to app_reader
  with check ((select app_has_role('owner')) and app_owns(document_id));
create policy its_owner_removes on document_grant for delete to app_reader
  using ((select app_has_role('owner')) and app_owns(document_id));
create policy operator on organisation for update to app_reader
  using ((select app_has_role('operator')));

---------------------------------------------------------------- signing in

-- Before the person is known there is no organisation to filter by, so these three look past
-- row security. They answer about one person, and only to somebody with a checked token.
create function sign_in_find(p_subject text, p_email text)
returns table (id uuid, org_id uuid, org_alias text, org_active boolean, status text, linked boolean)
language sql stable security definer set search_path = pg_catalog, public, pg_temp as $$
  select u.id, u.org_id, o.alias, coalesce(o.active, true), u.status, u.subject is not null
  from public.app_user u left join public.organisation o on o.id = u.org_id
  where u.subject = p_subject or (u.subject is null and lower(u.email) = lower(p_email))
  order by u.subject is null limit 1
$$;

-- Joins a person to their Keycloak account, once. An invitation is accepted by this.
create function sign_in_link(p_id uuid, p_subject text, p_name text) returns boolean
language sql volatile security definer set search_path = pg_catalog, public, pg_temp as $$
  with linked as (
    update public.app_user u
    set subject = p_subject, status = 'active',
        name = case when u.status = 'invited' and p_name <> '' then p_name else u.name end
    where u.id = p_id and u.subject is null and u.status in ('invited', 'active')
    returning 1)
  select exists (select 1 from linked)
$$;

-- Somebody Keycloak knows and we do not. The token's roles count this once.
-- Returns nothing when the e-mail address already belongs to somebody else.
create function sign_in_create(p_subject text, p_email text, p_name text, p_org_alias text, p_roles text[]) returns uuid
language plpgsql volatile security definer set search_path = pg_catalog, public, pg_temp as $$
declare
  the_org uuid;
  the_person uuid;
begin
  if p_org_alias is null then
    if not 'operator' = any (p_roles) then return null; end if;
  else
    select o.id into the_org from public.organisation o where o.alias = p_org_alias and o.active;
    if the_org is null then return null; end if;
  end if;
  insert into public.app_user (org_id, subject, email, name, job, status)
    values (the_org, p_subject, p_email, coalesce(nullif(p_name, ''), p_email), 'Joined through Keycloak', 'active')
    on conflict do nothing returning id into the_person;
  if the_person is null then return null; end if;
  insert into public.user_role (user_id, org_id, role)
    select the_person, the_org, r from unnest(array['owner', 'auditor', 'admin', 'operator']) r
    where r = any (p_roles) and (r = 'operator') = (the_org is null)
      and not (r = 'auditor' and 'admin' = any (p_roles));
  insert into public.group_member (org_id, group_id, user_id)
    select g.org_id, g.id, the_person from public.reader_group g where g.org_id = the_org and g.everyone;
  return the_person;
end $$;

alter function sign_in_find(text, text) owner to app_definer;
alter function sign_in_link(uuid, text, text) owner to app_definer;
alter function sign_in_create(text, text, text, text, text[]) owner to app_definer;
grant execute on function sign_in_find(text, text), sign_in_link(uuid, text, text), sign_in_create(text, text, text, text, text[]) to app_reader;

---------------------------------------------------------------- narrow views

-- Titles and status for administrators, who cannot read the documents.
create view admin_document with (security_barrier) as
  select d.id, d.title, d.owner_id, coalesce(newest.status, 'processing') as status, newest.reason
  from document d
  left join lateral (select v.status, v.reason from document_version v where v.document_id = d.id order by v.number desc limit 1) newest on true
  where d.org_id = app_org() and app_has_role('admin') and d.archived_at is null;

-- Numbers for the operator. No title, no name of a person.
create view platform_organisation with (security_barrier) as
  select o.id, o.name, o.active, o.monthly_limit,
    (select count(*) from app_user u where u.org_id = o.id) as people,
    (select count(*) from page p join document d on d.current_version_id = p.version_id where d.org_id = o.id) as pages
  from organisation o where app_has_role('operator');

alter view admin_document owner to app_definer;
alter view platform_organisation owner to app_definer;
grant execute on function app_has_role(text) to app_definer;
grant select on admin_document, platform_organisation to app_reader;
