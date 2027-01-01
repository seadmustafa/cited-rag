package io.github.seadmustafa.citedrag.answer;

import io.github.seadmustafa.citedrag.access.Access;
import io.github.seadmustafa.citedrag.access.NotFound;
import io.github.seadmustafa.citedrag.access.Refused;
import io.github.seadmustafa.citedrag.audit.AuditLog;
import io.github.seadmustafa.citedrag.retrieval.Trace;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Keeps questions and their answers. Each method is one short transaction, so none is open while the model writes. */
@Component
class Runs {
  /** @param before the reader's earlier questions in this conversation, oldest first */
  record Begun(UUID id, String question, List<String> before, int readablePages) {}
  record Spent(String model, long input, long output, BigDecimal cost) {}
  /** @param step the step of research, or 0 */
  record Searched(int step, Trace trace) {}
  /** @param given every passage the model was given, by its id */
  record Result(Event.Outcome outcome, Event.Because because, String searchedAs, List<Searched> searches, Map<UUID, Trace.Found> given, List<Event.Step> steps, List<Event.Claim> claims, Spent spent, long tookMs) {}

  private static final int REMEMBERED = 5;

  private final Access access;
  private final JdbcClient db;
  private final AuditLog log;

  Runs(Access access, JdbcClient db, AuditLog log) {
    this.access = access;
    this.db = db;
    this.log = log;
  }

  Begun begin(String question, UUID follows, String mode, String configHash) {
    return access.withActor(actor -> {
      if (actor.orgId() == null) throw new Refused("The platform operator belongs to no organisation and has nothing to search.");
      var before = follows == null ? List.<String>of() : db.sql("""
        with recursive before as (
          select id, follows_id, question, 1 as back from question_run where id = ?
          union all
          select r.id, r.follows_id, r.question, b.back + 1 from question_run r join before b on r.id = b.follows_id where b.back < ?
        ) select question from before order by back desc
        """).params(follows, REMEMBERED).query(String.class).list();
      if (follows != null && before.isEmpty()) throw new NotFound();
      var id = db.sql("insert into question_run (org_id, user_id, follows_id, question, config_hash, mode) values (?, ?, ?, ?, ?, ?) returning id")
        .param(1, actor.orgId()).param(2, actor.id()).param(3, follows, java.sql.Types.OTHER).param(4, question).param(5, configHash).param(6, mode).query(UUID.class).single();
      var pages = db.sql("select count(*) from page g join document d on d.current_version_id = g.version_id where d.archived_at is null").query(Integer.class).single();
      return new Begun(id, question, before, pages);
    });
  }

  void finish(Begun run, Result r) {
    access.withActor(_ -> {
      db.sql("update question_run set searched_as = ?, outcome = ?, because = ?, model = ?, input_tokens = ?, output_tokens = ?, cost = ?, took_ms = ? where id = ?")
        .param(1, r.searchedAs(), java.sql.Types.VARCHAR).param(2, r.outcome().code()).param(3, r.because() == null ? null : r.because().code(), java.sql.Types.VARCHAR)
        .param(4, r.spent().model(), java.sql.Types.VARCHAR).param(5, r.spent().input()).param(6, r.spent().output()).param(7, r.spent().cost()).param(8, r.tookMs()).param(9, run.id()).update();
      for (var s : r.steps()) db.sql("insert into research_step (run_id, number, question, because, state) values (?, ?, ?, ?, ?)")
        .param(1, run.id()).param(2, s.id()).param(3, s.question()).param(4, s.because(), java.sql.Types.VARCHAR).param(5, s.state().code()).update();
      for (var searched : r.searches()) {
        var trace = searched.trace();
        var kept = trace.kept().stream().map(Trace.Found::passageId).collect(Collectors.toSet());
        hits(run.id(), searched.step(), "meaning", trace.meaning(), Set.of());
        hits(run.id(), searched.step(), "words", trace.words(), Set.of());
        hits(run.id(), searched.step(), "merged", trace.merged(), trace.reranked().isEmpty() ? kept : Set.of());
        hits(run.id(), searched.step(), "reranked", trace.reranked(), kept);
      }
      for (var claim : r.claims()) {
        // A source that was deleted or closed while the model wrote takes the words with it.
        var open = db.sql("select id from passage where id = any(?)").param(claim.passageIds().toArray(UUID[]::new)).query(UUID.class).set();
        db.sql("insert into claim (run_id, position, mode, body, research_step) values (?, ?, ?, ?, ?)").param(1, run.id()).param(2, claim.position()).param(3, claim.mode().code())
          .param(4, open.containsAll(claim.passageIds()) ? claim.text() : null, java.sql.Types.VARCHAR).param(5, claim.step() == null ? 0 : claim.step()).update();
        int place = 1;
        for (var passage : claim.passageIds()) if (open.contains(passage))
          db.sql("insert into claim_source (run_id, position, place, passage_id, source) values (?, ?, ?, ?, ?)").params(run.id(), claim.position(), place++, passage, name(r.given().get(passage))).update();
      }
      log.record(AuditLog.Kind.QUESTION, run.question(), r.outcome().code(), r.claims().stream().flatMap(c -> c.passageIds().stream()).map(p -> name(r.given().get(p))).distinct().toList());
      return null;
    });
  }

  private static String name(Trace.Found f) { return "%s, version %d, page %d".formatted(f.title(), f.version(), f.page()); }

  /** A passage that was deleted in the meantime is left out. */
  private void hits(UUID run, int researchStep, String step, List<Trace.Hit> hits, Set<UUID> kept) {
    if (hits.isEmpty()) return;
    db.sql("""
      insert into run_hit (run_id, research_step, step, rank, passage_id, score, kept)
      select ?, ?, ?, h.rank, h.passage, h.score, h.kept from unnest(?::int[], ?::uuid[], ?::float8[], ?::boolean[]) h (rank, passage, score, kept) join passage p on p.id = h.passage
      """).params(run, researchStep, step, hits.stream().map(Trace.Hit::rank).toArray(Integer[]::new), hits.stream().map(Trace.Hit::passageId).toArray(UUID[]::new),
        hits.stream().map(Trace.Hit::score).toArray(Double[]::new), hits.stream().map(h -> kept.contains(h.passageId())).toArray(Boolean[]::new)).update();
  }
}
