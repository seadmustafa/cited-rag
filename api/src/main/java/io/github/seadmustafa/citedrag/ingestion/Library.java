package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.access.Access;
import io.github.seadmustafa.citedrag.access.Documents;
import io.github.seadmustafa.citedrag.access.NotFound;
import io.github.seadmustafa.citedrag.audit.AuditLog;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** What is kept of a document, for people who may open it. Row security decides who that is. */
@Component
public class Library {
  public record Page(UUID documentId, int version, int number, int width, int height, List<Passage> passages) {}
  public record Passage(UUID id, String heading, String text, boolean suspicious, List<Box> boxes) {}
  public record Box(float x, float y, float w, float h) {}
  public record Version(int number, Instant addedAt, int pages) {}
  public record File(String name, String mediaType, byte[] content) {}
  /** Numbers only. No test questions exist before phase 3. */
  public record Impact(long people, int versions, int testQuestions) {}

  private record Sheet(UUID id, int version, int width, int height) {}
  private record Stored(String fileName, String mediaType, String storageKey, String readingKey) {}

  private final Access access;
  private final Documents documents;
  private final JdbcClient db;
  private final AuditLog log;
  private final FileStore files;

  Library(Access access, Documents documents, JdbcClient db, AuditLog log, FileStore files) {
    this.access = access;
    this.documents = documents;
    this.db = db;
    this.log = log;
    this.files = files;
  }

  /** {@code version} is null for the current one. */
  public Page page(UUID documentId, int number, Integer version) {
    return access.withActor(_ -> {
      var sheet = db.sql("""
        select p.id, v.number as version, p.width, p.height
        from document d join document_version v on v.document_id = d.id join page p on p.version_id = v.id
        where d.id = :id and p.number = :number and (v.number = :version or :version::int is null and v.id = d.current_version_id)
        """).param("id", documentId).param("number", number).param("version", version, java.sql.Types.INTEGER).query(Sheet.class).optional().orElseThrow(NotFound::new);
      var passages = new ArrayList<Passage>();
      db.sql("""
        select s.id, s.heading_path, s.body, s.suspicious, b.x, b.y, b.w, b.h
        from passage s left join passage_box b on b.passage_id = s.id where s.page_id = ? order by s.position, b.position
        """).param(sheet.id()).query(r -> {
          var id = r.getObject("id", UUID.class);
          if (passages.isEmpty() || !passages.getLast().id().equals(id)) {
            var path = r.getString("heading_path");
            passages.add(new Passage(id, path.substring(path.lastIndexOf(" › ") < 0 ? 0 : path.lastIndexOf(" › ") + 3), r.getString("body"), r.getBoolean("suspicious"), new ArrayList<>()));
          }
          if (r.getObject("x") != null) passages.getLast().boxes().add(new Box(r.getFloat("x"), r.getFloat("y"), r.getFloat("w"), r.getFloat("h")));
        });
      return new Page(documentId, sheet.version(), number, sheet.width(), sheet.height(), passages);
    });
  }

  public List<Version> versions(UUID documentId) {
    return access.withActor(_ -> {
      var all = db.sql("select number, added_at, (select count(*) from page p where p.version_id = v.id) as pages from document_version v where document_id = ? order by number desc").param(documentId)
        .query((r, _) -> new Version(r.getInt("number"), r.getObject("added_at", OffsetDateTime.class).toInstant(), r.getInt("pages"))).list();
      if (all.isEmpty()) throw new NotFound();
      return all;
    });
  }

  /** As it was added, or with {@code readingCopy} as the PDF whose pages the positions belong to. */
  public File file(UUID documentId, boolean readingCopy) {
    var stored = access.withActor(_ -> db.sql("select v.file_name, v.media_type, v.storage_key, v.reading_key from document d join document_version v on v.id = d.current_version_id where d.id = ?")
      .param(documentId).query(Stored.class).optional().orElseThrow(NotFound::new));
    return readingCopy && stored.readingKey() != null
      ? new File(stored.fileName() + ".pdf", FileKind.PDF.mediaType, files.get(stored.readingKey()))
      : new File(stored.fileName(), stored.mediaType(), files.get(stored.storageKey()));
  }

  public Impact impact(UUID documentId) {
    return access.withActor(actor -> {
      documents.checkDelete(actor, documentId);
      return db.sql("select app_document_people(:id) as people, (select count(*) from document_version where document_id = :id) as versions, 0 as test_questions").param("id", documentId).query(Impact.class).single();
    });
  }

  /** Text, versions and groups go now, in one transaction. The files are deleted by {@link Worker} right after. */
  public void delete(UUID documentId) {
    access.withActor(actor -> {
      var document = documents.checkDelete(actor, documentId);
      db.sql("delete from document where id = ?").param(documentId).update();
      log.record(AuditLog.Kind.DOCUMENT, "Deleted “" + document.title() + "”");
      return null;
    });
  }
}
