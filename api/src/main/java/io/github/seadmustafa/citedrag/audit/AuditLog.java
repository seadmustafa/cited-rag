package io.github.seadmustafa.citedrag.audit;

import com.fasterxml.jackson.annotation.JsonValue;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * All methods need the transaction of the person they are about. For {@link #record} that also means
 * the entry and the change it describes are saved together or not at all.
 */
@Component
public class AuditLog {
  public enum Kind {
    QUESTION, ACCESS, DOCUMENT, SETTINGS, PLATFORM;

    @JsonValue
    public String code() { return name().toLowerCase(Locale.ROOT); }
  }

  /** {@code text} is null when this person may know that something happened, but not what. Or when the question was deleted. */
  public record Entry(long id, Instant at, String actor, Kind kind, String text, String result, List<String> sources) {}

  private final JdbcClient db;

  AuditLog(JdbcClient db) { this.db = db; }

  @Transactional(propagation = Propagation.MANDATORY)
  public void record(Kind kind, String text) { record(kind, text, null, List.of()); }

  /** @param sources names of documents, which still make sense after the documents are deleted */
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(Kind kind, String text, String result, List<String> sources) {
    db.sql("select audit_record(?, ?, ?, ?)").params(kind.code(), text, result, sources.toArray(String[]::new)).query().singleRow();
  }

  /** The entry is tied to the question. When the reader deletes it, its words leave the log too. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void recordQuestion(UUID run, String result, List<String> sources) {
    db.sql("select audit_question(?, ?, ?)").params(run, result, sources.toArray(String[]::new)).query().singleRow();
  }

  /** The view decides which entries, and which parts of them, this person sees. */
  @Transactional(propagation = Propagation.MANDATORY)
  public List<Entry> visible(Instant before, Kind kind, int limit) {
    return db.sql("""
      select * from visible_log
      where (:before::timestamptz is null or at < :before) and (:kind::text is null or kind = :kind)
      order by at desc, id desc limit :limit
      """).param("before", before == null ? null : OffsetDateTime.ofInstant(before, ZoneOffset.UTC), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
      .param("kind", kind == null ? null : kind.code(), java.sql.Types.VARCHAR).param("limit", limit)
      .query((r, _) -> new Entry(r.getLong("id"), r.getObject("at", OffsetDateTime.class).toInstant(), r.getString("actor"),
        Kind.valueOf(r.getString("kind").toUpperCase(Locale.ROOT)), r.getString("text"), r.getString("result"), List.of((String[]) r.getArray("sources").getArray())))
      .list();
  }
}
