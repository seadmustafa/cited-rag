package io.github.seadmustafa.citedrag.answer;

import com.fasterxml.jackson.annotation.JsonValue;
import io.github.seadmustafa.citedrag.access.Access;
import io.github.seadmustafa.citedrag.access.NotFound;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** A reader's own questions. What they may open is decided when they look, and not when they asked. */
@Component
public class History {
  /** @param pages the pages the answer rested on, as they were then */
  public record Asked(UUID id, String question, String searchedAs, UUID follows, String mode, Instant askedAt, Event.Outcome outcome, boolean markedWrong, List<CitedPage> pages) {}
  /** @param documentId null when the document is deleted */
  public record CitedPage(UUID documentId, String title, int version, int page, State state) {}
  public enum State { CURRENT, REPLACED, CLOSED, DELETED; @JsonValue String code() { return name().toLowerCase(Locale.ROOT); } }

  private static final Pattern SOURCE = Pattern.compile("(.*), version (\\d+), page (\\d+)", Pattern.DOTALL);

  private final Access access;
  private final JdbcClient db;

  History(Access access, JdbcClient db) { this.access = access; this.db = db; }

  /** @param before only what was asked earlier, or null */
  public List<Asked> mine(Instant before, int limit) {
    return access.withActor(_ -> {
      var asked = new LinkedHashMap<UUID, Asked>();
      // A question without an outcome was cut off with the API, unless it is running now.
      db.sql("""
        select id, question, searched_as, follows_id, mode, asked_at, coalesce(outcome, 'stopped') as outcome, marked_wrong_at is not null as wrong from question_run
        where (:before::timestamptz is null or asked_at < :before) order by asked_at desc, id desc limit :limit
        """).param("before", before == null ? null : OffsetDateTime.ofInstant(before, ZoneOffset.UTC), java.sql.Types.TIMESTAMP_WITH_TIMEZONE).param("limit", limit)
        .query((r, _) -> new Asked(r.getObject("id", UUID.class), r.getString("question"), r.getString("searched_as"), r.getObject("follows_id", UUID.class), r.getString("mode"),
          r.getObject("asked_at", OffsetDateTime.class).toInstant(), Event.Outcome.valueOf(r.getString("outcome").toUpperCase(Locale.ROOT)), r.getBoolean("wrong"), new ArrayList<>()))
        .list().forEach(a -> asked.put(a.id(), a));
      // Row security leaves the joined columns empty when this person can no longer open the document.
      db.sql("""
        select s.run_id, s.source, s.passage_id, d.id as document_id, g.version_id = d.current_version_id as current
        from claim_source s left join passage p on p.id = s.passage_id left join page g on g.id = p.page_id left join document d on d.id = p.document_id and d.archived_at is null
        where s.run_id = any(?) order by s.position, s.place
        """).param(asked.keySet().toArray(UUID[]::new)).query(r -> {
          var source = SOURCE.matcher(r.getString("source"));
          if (!source.matches()) throw new IllegalStateException("A source that cannot be read");
          var document = r.getObject("document_id", UUID.class);
          var state = r.getObject("passage_id") == null ? State.DELETED : document == null ? State.CLOSED : r.getBoolean("current") ? State.CURRENT : State.REPLACED;
          var page = new CitedPage(document, source.group(1), Integer.parseInt(source.group(2)), Integer.parseInt(source.group(3)), state);
          var pages = asked.get(r.getObject("run_id", UUID.class)).pages();
          if (!pages.contains(page)) pages.add(page);
        });
      return List.copyOf(asked.values());
    });
  }

  /** The words go everywhere, also in the log. The log keeps the time and the sources. */
  public void forget(UUID id) { change("delete from question_run where id = ?", id); }

  public void markWrong(UUID id) { change("update question_run set marked_wrong_at = coalesce(marked_wrong_at, clock_timestamp()) where id = ?", id); }

  /** Row security finds only questions of this person. */
  private void change(String sql, UUID id) {
    access.withActor(_ -> {
      if (db.sql(sql).param(id).update() == 0) throw new NotFound();
      return null;
    });
  }
}
