package io.github.seadmustafa.citedrag.access;

import io.github.seadmustafa.citedrag.audit.AuditLog;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** All organisations, for the platform operator. Numbers only: nothing here can look inside one. */
@Component
public class Organisations {
  public record Organisation(UUID id, String name, boolean active, int people, int pages, BigDecimal monthlyLimit) {}

  private final Access access;
  private final JdbcClient db;
  private final AuditLog log;

  Organisations(Access access, JdbcClient db, AuditLog log) {
    this.access = access;
    this.db = db;
    this.log = log;
  }

  public List<Organisation> all() {
    return access.withActor(actor -> {
      Rules.check(actor, new Command.ChangeOrganisation());
      return db.sql("select * from platform_organisation order by name").query(Organisation.class).list();
    });
  }

  /** What is null stays as it is. */
  public Organisation change(UUID id, Boolean active, BigDecimal monthlyLimit) {
    return access.withActor(actor -> {
      Rules.check(actor, new Command.ChangeOrganisation());
      db.sql("select id from organisation where id = ? for update").param(id).query(UUID.class).optional().orElseThrow(NotFound::new);
      var before = one(id);
      if (active != null && active != before.active()) {
        db.sql("update organisation set active = ? where id = ?").params(active, id).update();
        log.record(AuditLog.Kind.PLATFORM, (active ? "Restored" : "Suspended") + " the organisation " + before.name());
      }
      if (monthlyLimit != null && monthlyLimit.compareTo(before.monthlyLimit()) != 0) {
        db.sql("update organisation set monthly_limit = ? where id = ?").params(monthlyLimit, id).update();
        log.record(AuditLog.Kind.PLATFORM, "Set the monthly limit of " + before.name() + " to $" + monthlyLimit.toPlainString());
      }
      return one(id);
    });
  }

  private Organisation one(UUID id) {
    return db.sql("select * from platform_organisation where id = ?").param(id).query(Organisation.class).single();
  }
}
