package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.access.Access;
import io.github.seadmustafa.citedrag.access.Actor;
import io.github.seadmustafa.citedrag.access.Documents;
import io.github.seadmustafa.citedrag.access.NotFound;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Takes files in. Reading them is the work of {@link Worker}, so nobody waits for it. */
@Component
public class Uploads {
  public record Progress(UUID id, UUID documentId, String status, String reason) {}

  private final Access access;
  private final Documents documents;
  private final JdbcClient db;
  private final FileStore files;

  Uploads(Access access, Documents documents, JdbcClient db, FileStore files) {
    this.access = access;
    this.documents = documents;
    this.db = db;
    this.files = files;
  }

  /** {@code documentId} is null for a new document. A new version keeps the groups that the document has. */
  public Progress submit(String fileName, byte[] content, String title, UUID documentId, Set<UUID> groupIds) {
    var name = Layout.clean(fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1));
    if (name.length() > 200) name = name.substring(name.length() - 200);
    var sha = sha256(content);
    var orgId = access.withActor(actor -> { check(actor, documentId, groupIds, sha); return actor.orgId(); });
    var kind = FileKind.recognise(name, content);
    if (kind == null) throw new UnsupportedFile("Add a PDF, a Word document (.docx) or a Markdown file.");
    // The file goes first and outside a transaction, because it can be slow. Without a job it is taken away again.
    var key = files.put(orgId, content, kind.mediaType);
    try {
      var finalName = name;
      return access.withActor(actor -> {
        var known = check(actor, documentId, groupIds, sha);
        var given = title == null ? "" : Layout.clean(title);
        return db.sql("""
          insert into ingestion_job (org_id, owner_id, document_id, new_document, title, file_name, media_type, sha256, storage_key, group_ids)
          values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::uuid[]) returning id, document_id, status, reason
          """).params(actor.orgId(), actor.id(), documentId == null ? UUID.randomUUID() : documentId, documentId == null,
            known != null ? known.title() : given.isEmpty() ? withoutEnding(finalName) : given, finalName, kind.mediaType, sha, key,
            documentId == null ? groupIds.toArray(UUID[]::new) : new UUID[0]).query(Progress.class).single();
      });
    } catch (RuntimeException e) {
      files.delete(key);
      throw e;
    }
  }

  /** Null for a new document. Looks only at the person's own documents, so the answer tells nothing about others. */
  private Documents.Owned check(Actor actor, UUID documentId, Set<UUID> groupIds, String sha) {
    var known = documentId == null ? null : documents.checkNewVersion(actor, documentId);
    if (known == null) documents.checkNew(actor, groupIds);
    // Two equal uploads at the same moment: the second waits here and then finds the first.
    db.sql("select pg_advisory_xact_lock(hashtextextended(?, 1))").param(actor.id() + sha).query().singleRow();
    if (db.sql("select exists (select 1 from ingestion_job where owner_id = ? and sha256 = ? and status in ('waiting', 'processing'))").params(actor.id(), sha).query(Boolean.class).single())
      throw new AlreadyHere("This file is already being processed.");
    db.sql("""
      select d.title from document d join document_version v on v.id = d.current_version_id
      where d.owner_id = :me and v.sha256 = :sha and (:document::uuid is null or d.id = :document) limit 1
      """).param("me", actor.id()).param("sha", sha).param("document", documentId, java.sql.Types.OTHER).query(String.class).optional()
      .ifPresent(there -> { throw new AlreadyHere("You already have this file, as “" + there + "”."); });
    return known;
  }

  public Progress progress(UUID jobId) {
    return access.withActor(_ -> db.sql("select id, document_id, status, reason from ingestion_job where id = ?").param(jobId).query(Progress.class).optional().orElseThrow(NotFound::new));
  }

  private static String withoutEnding(String name) { return name.contains(".") ? name.substring(0, name.lastIndexOf('.')).replace('_', ' ') : name; }

  static String sha256(byte[] content) {
    try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
}
