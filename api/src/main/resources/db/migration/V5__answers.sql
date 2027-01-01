-- Questions, what was found for them and what was answered. And what the answers cost.

create table question_run (
  id            uuid primary key default uuidv7(),
  org_id        uuid not null,
  user_id       uuid not null,
  follows_id    uuid,
  question      text not null check (length(question) between 1 and 300),
  searched_as   text,                                 -- set when a follow-up was rewritten
  outcome       text check (outcome in ('answered', 'quoted', 'refused', 'stopped', 'failed')), -- empty while it runs
  because       text check (because in ('unavailable', 'limit')),                               -- why it is only quoted
  config_hash   text not null,                        -- prompt, model and search settings
  model         text,
  input_tokens  bigint not null default 0,
  output_tokens bigint not null default 0,
  cost          numeric(12, 6) not null default 0,
  took_ms       bigint,
  asked_at      timestamptz not null default clock_timestamp(),
  unique (id, user_id, org_id),
  foreign key (user_id, org_id) references app_user (id, org_id) on delete cascade,
  -- Only a question of the same person can be followed.
  foreign key (follows_id, user_id, org_id) references question_run (id, user_id, org_id) on delete set null (follows_id)
);
create index question_run_user_idx on question_run (user_id, asked_at desc);
create index question_run_follows_idx on question_run (follows_id);

create table run_hit (
  run_id     uuid not null references question_run (id) on delete cascade,
  step       text not null check (step in ('meaning', 'words', 'merged', 'reranked')),
  rank       int  not null,
  passage_id uuid not null references passage (id) on delete cascade,
  score      double precision not null,
  kept       boolean not null,
  primary key (run_id, step, rank)
);
create index run_hit_passage_idx on run_hit (passage_id);

create table claim (
  run_id   uuid not null references question_run (id) on delete cascade,
  position int  not null,
  mode     text not null check (mode in ('written', 'quoted')),
  body     text,                                      -- empty once a document behind it was deleted
  primary key (run_id, position)
);
create table claim_source (
  run_id     uuid not null,
  position   int  not null,
  place      int  not null,
  passage_id uuid references passage (id) on delete set null,
  source     text not null,                           -- title, version and page. Stays after a deletion
  primary key (run_id, position, place),
  foreign key (run_id, position) references claim (run_id, position) on delete cascade
);
create index claim_source_passage_idx on claim_source (passage_id);

do $$
declare t text;
begin
  foreach t in array array['question_run', 'run_hit', 'claim', 'claim_source'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
  end loop;
end $$;

-- A question belongs to the person who asked. No role opens it, and auditors read the log instead.
grant select, insert on question_run, run_hit, claim, claim_source to app_reader;
grant update (searched_as, outcome, because, model, input_tokens, output_tokens, cost, took_ms) on question_run to app_reader;
create policy same_org on question_run as restrictive for all to app_reader
  using (org_id is not distinct from (select app_org()) and (select app_active()));
create policy own on question_run for all to app_reader using (user_id = (select app_user_id()));
create policy own on run_hit for all to app_reader using (exists (select 1 from question_run r where r.id = run_id));
create policy own on claim   for all to app_reader using (exists (select 1 from question_run r where r.id = run_id));
create policy own on claim_source for select to app_reader using (exists (select 1 from question_run r where r.id = run_id));
-- A source is a passage this person can open at this moment.
create policy own_and_readable on claim_source for insert to app_reader
  with check (exists (select 1 from question_run r where r.id = run_id) and exists (select 1 from passage p where p.id = passage_id));

-- When a source disappears, the words that came from it go in the same transaction.
create function forget_claim() returns trigger language plpgsql security definer set search_path = pg_catalog, public, pg_temp as $$
begin
  update public.claim c set body = null where c.run_id = old.run_id and c.position = old.position;
  return null;
end $$;
grant select, update on claim to app_definer;
alter function forget_claim() owner to app_definer;
create trigger forget_claim after update of passage_id on claim_source
  for each row when (old.passage_id is not null and new.passage_id is null) execute function forget_claim();

---------------------------------------------------------------- what it costs

create table usage_month (
  org_id        uuid not null references organisation (id) on delete cascade,
  month         date not null,
  input_tokens  bigint not null default 0,
  output_tokens bigint not null default 0,
  cost          numeric(14, 6) not null default 0,
  primary key (org_id, month)
);
-- Set aside before a call, so that many questions at once cannot pass the limit together.
create table usage_reservation (
  id     uuid primary key default uuidv7(),
  org_id uuid not null references organisation (id) on delete cascade,
  cost   numeric(14, 6) not null,
  at     timestamptz not null default clock_timestamp()
);
create index usage_reservation_org_idx on usage_reservation (org_id);
alter table usage_month enable row level security;
alter table usage_month force row level security;
alter table usage_reservation enable row level security;
alter table usage_reservation force row level security;
grant select, insert, update on usage_month to app_definer;
grant select, insert, delete on usage_reservation to app_definer;

create function usage_this_month() returns date language sql stable
  return date_trunc('month', now() at time zone 'utc')::date;

-- Returns nothing when the limit would be passed. The row of the month is locked, so reservations wait for each other.
create function usage_reserve(p_cost numeric) returns uuid
language plpgsql volatile security definer set search_path = pg_catalog, public, pg_temp as $$
declare
  the_org uuid := public.app_org();
  lost numeric;
  spent numeric;
  the_id uuid;
begin
  if the_org is null or not public.app_active() or p_cost < 0 then return null; end if;
  insert into public.usage_month (org_id, month) values (the_org, public.usage_this_month()) on conflict do nothing;
  perform 1 from public.usage_month where org_id = the_org and month = public.usage_this_month() for update;
  -- The API stopped before it could say what a call cost. Count all of it, so that the limit holds.
  with old as (delete from public.usage_reservation where org_id = the_org and at < clock_timestamp() - interval '10 minutes' returning cost)
    select coalesce(sum(cost), 0) into lost from old;
  update public.usage_month set cost = cost + lost where org_id = the_org and month = public.usage_this_month() returning cost into spent;
  spent := spent + (select coalesce(sum(cost), 0) from public.usage_reservation where org_id = the_org);
  insert into public.usage_reservation (org_id, cost)
    select the_org, p_cost from public.organisation o where o.id = the_org and spent + p_cost <= o.monthly_limit
    returning id into the_id;
  return the_id;
end $$;

-- A reservation is settled once. What was counted already is not counted twice.
create function usage_settle(p_id uuid, p_cost numeric, p_input bigint, p_output bigint) returns void
language plpgsql volatile security definer set search_path = pg_catalog, public, pg_temp as $$
declare the_org uuid := public.app_org();
begin
  if p_cost < 0 or p_input < 0 or p_output < 0 then raise exception 'negative usage'; end if;
  perform 1 from public.usage_month where org_id = the_org and month = public.usage_this_month() for update;
  delete from public.usage_reservation where id = p_id and org_id = the_org;
  if not found then return; end if;
  insert into public.usage_month as m (org_id, month, input_tokens, output_tokens, cost)
    values (the_org, public.usage_this_month(), p_input, p_output, p_cost)
    on conflict (org_id, month) do update
    set input_tokens = m.input_tokens + excluded.input_tokens, output_tokens = m.output_tokens + excluded.output_tokens, cost = m.cost + excluded.cost;
end $$;
alter function usage_reserve(numeric) owner to app_definer;
alter function usage_settle(uuid, numeric, bigint, bigint) owner to app_definer;
grant execute on function usage_this_month() to app_definer;
grant execute on function usage_reserve(numeric), usage_settle(uuid, numeric, bigint, bigint) to app_reader;
