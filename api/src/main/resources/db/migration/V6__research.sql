-- Research: one question, answered in several steps.

alter table question_run add column mode text not null default 'quick' check (mode in ('quick', 'research'));

create table research_step (
  run_id   uuid not null references question_run (id) on delete cascade,
  number   int  not null check (number between 1 and 6),
  question text not null,    -- made from the reader's own words, or "Read clause 5". Never the text of a document
  because  text,             -- which clause led to it. Empty for the steps that were planned
  state    text not null check (state in ('waiting', 'searching', 'found', 'quoted', 'nothing')),
  primary key (run_id, number)
);
alter table research_step enable row level security;
alter table research_step force row level security;
grant select, insert on research_step to app_reader;
create policy own on research_step for all to app_reader using (exists (select 1 from question_run r where r.id = run_id));

-- 0 for a question that is answered with one search.
alter table run_hit add column research_step int not null default 0;
alter table run_hit drop constraint run_hit_pkey, add primary key (run_id, research_step, step, rank);
alter table claim add column research_step int not null default 0;
