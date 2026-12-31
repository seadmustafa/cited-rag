package io.github.seadmustafa.citedrag.access;

import io.github.seadmustafa.citedrag.audit.AuditLog;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Which documents a person may open, and who decides that. */
@Component
public class Documents {
  public record Document(UUID id, String title, int version, int pages) {}
  /** What an administrator sees of a document they may not read. */
  public record Status(UUID id, String title, UUID ownerId, String status, String reason) {}
  public record Owned(UUID orgId, UUID ownerId, String title) {}

  private final Access access;
  private final JdbcClient db;
  private final AuditLog log;

  Documents(Access access, JdbcClient db, AuditLog log) {
    this.access = access;
    this.db = db;
    this.log = log;
  }

  /** There is no filter here. Row security leaves only what this person may open. */
  public List<Document> readable() {
    return access.withActor(_ -> db.sql("""
      select d.id, d.title, v.number as version, (select count(*) from page p where p.version_id = v.id) as pages
      from document d join document_version v on v.id = d.current_version_id
      where d.archived_at is null order by d.title
      """).query(Document.class).list());
  }

  /** May this person add a document that these groups can open? Belongs inside {@link Access#withActor}. */
  public void checkNew(Actor actor, Set<UUID> groupIds) {
    Rules.check(actor, new Command.Publish(null));
    for (var id : groupIds) Group.find(db, id);
  }
  public Owned checkNewVersion(Actor actor, UUID documentId) {
    // Without the role nothing about the document matters, and nothing is told about it.
    Rules.check(actor, new Command.Publish(null));
    var document = find(documentId);
    Rules.check(actor, new Command.Publish(document.ownerId()));
    return document;
  }
  public Owned checkDelete(Actor actor, UUID documentId) {
    var document = find(documentId);
    Rules.check(actor, new Command.Delete(document.ownerId()));
    return document;
  }
  private Owned find(UUID id) {
    return db.sql("select org_id, owner_id, title from document where id = ?").param(id).query(Owned.class).optional().orElseThrow(NotFound::new);
  }

  public List<Status> all() {
    return access.withActor(actor -> {
      Rules.require(actor, Role.ADMIN, "Only an administrator can see the list of all documents.");
      return db.sql("select id, title, owner_id, status, reason from admin_document order by title").query(Status.class).list();
    });
  }

  public void replaceGrants(UUID documentId, Set<UUID> groupIds) {
    access.withActor(actor -> {
      var document = find(documentId);
      Rules.check(actor, new Command.SetGrant(document.ownerId(), document.orgId(), document.orgId()));
      // One change at a time for each document, so that two of them cannot mix.
      db.sql("select pg_advisory_xact_lock(hashtextextended(?, 0))").param(documentId.toString()).query().singleRow();
      var before = new HashSet<>(db.sql("select group_id from document_grant where document_id = ?").param(documentId).query(UUID.class).list());
      for (var id : before) if (!groupIds.contains(id)) {
        db.sql("delete from document_grant where document_id = ? and group_id = ?").params(documentId, id).update();
        log.record(AuditLog.Kind.ACCESS, "Closed “" + document.title() + "” for " + Group.find(db, id).name());
      }
      for (var id : groupIds) if (!before.contains(id)) {
        var group = Group.find(db, id);
        Rules.check(actor, new Command.SetGrant(document.ownerId(), document.orgId(), group.orgId()));
        db.sql("insert into document_grant (org_id, document_id, group_id) values (?, ?, ?)").params(document.orgId(), documentId, id).update();
        log.record(AuditLog.Kind.ACCESS, "Opened “" + document.title() + "” to " + group.name());
      }
      return null;
    });
  }
}
