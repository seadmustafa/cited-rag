package io.github.seadmustafa.citedrag.access;

import io.github.seadmustafa.citedrag.audit.AuditLog;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The people of one organisation, for its administrators. And each person's view of themselves. */
@Component
public class People {
  public record Me(UUID id, String name, String email, String organisation, Set<Role> roles, List<UUID> groupIds) {}
  public record Person(UUID id, String name, String email, Set<Role> roles, List<UUID> groupIds, String status) {}
  /** What is null stays as it is. */
  public record Change(Set<Role> roles, Set<UUID> groupIds, Boolean active) {}

  private record Row(UUID id, UUID orgId, String name, String email, String status, String[] roles, UUID[] groupIds) {
    Set<Role> held() { var all = new HashSet<Role>(); for (var r : roles) all.add(Role.of(r)); return all; }
    Person person() { return new Person(id, name, email, held(), List.of(groupIds), status); }
  }
  private static final String ROWS = """
    select u.id, u.org_id, u.name, u.email, u.status,
      array(select r.role from user_role r where r.user_id = u.id order by r.role) as roles,
      array(select m.group_id from group_member m where m.user_id = u.id order by m.group_id) as group_ids
    from app_user u
    """;

  private final Access access;
  private final JdbcClient db;
  private final AuditLog log;

  People(Access access, JdbcClient db, AuditLog log) {
    this.access = access;
    this.db = db;
    this.log = log;
  }

  public Me me() {
    return access.withActor(actor -> {
      var row = row(actor.id());
      var organisation = db.sql("select name from organisation where id = ?").param(actor.orgId()).query(String.class).optional().orElse(null);
      return new Me(row.id(), row.name(), row.email(), organisation, actor.roles(), List.of(row.groupIds()));
    });
  }

  public List<Person> all() {
    return access.withActor(actor -> {
      Rules.require(actor, Role.ADMIN, "Only an administrator can see the people of an organisation.");
      return db.sql(ROWS + "order by u.name").query(this::map).list().stream().map(Row::person).toList();
    });
  }

  /** All of it happens, with its log entries, or none of it. */
  public Person change(UUID personId, Change change) {
    return access.withActor(actor -> {
      Rules.require(actor, Role.ADMIN, "Only an administrator can change people.");
      // Checked before the row is locked, because row security hides one's own row from the lock.
      if (personId.equals(actor.id())) Rules.check(actor, new Command.SetActive(personId, actor.orgId()));
      // The lock keeps two administrators from working on the same person at once.
      db.sql("select id from app_user where id = ? for update").param(personId).query(UUID.class).optional().orElseThrow(NotFound::new);
      var before = row(personId);
      if (change.active() != null) setActive(actor, before, change.active());
      if (change.roles() != null) setRoles(actor, before, change.roles());
      if (change.groupIds() != null) setGroups(actor, before, change.groupIds());
      return row(personId).person();
    });
  }

  private void setActive(Actor actor, Row person, boolean on) {
    Rules.check(actor, new Command.SetActive(person.id(), person.orgId()));
    if (on != person.status().equals("suspended")) return;
    // Somebody who never signed in goes back to being invited.
    db.sql("update app_user set status = case when not :on then 'suspended' when subject is null then 'invited' else 'active' end where id = :id")
      .param("on", on).param("id", person.id()).update();
    log.record(AuditLog.Kind.ACCESS, (on ? "Restored " : "Suspended ") + person.name());
  }

  private void setRoles(Actor actor, Row person, Set<Role> wanted) {
    var held = person.held();
    // Take first, then give, so that an auditor can become an administrator in one step.
    for (var role : Role.values()) if (held.contains(role) && !wanted.contains(role)) {
      Rules.check(actor, new Command.SetRole(person.id(), person.orgId(), held, role, false));
      db.sql("delete from user_role where user_id = ? and role = ?").params(person.id(), role.code()).update();
      log.record(AuditLog.Kind.ACCESS, "Took the role " + role.title + " from " + person.name());
    }
    held.retainAll(wanted);
    for (var role : Role.values()) if (wanted.contains(role) && !held.contains(role)) {
      Rules.check(actor, new Command.SetRole(person.id(), person.orgId(), held, role, true));
      db.sql("insert into user_role (user_id, org_id, role) values (?, ?, ?)").params(person.id(), person.orgId(), role.code()).update();
      log.record(AuditLog.Kind.ACCESS, "Gave the role " + role.title + " to " + person.name());
      held.add(role);
    }
  }

  private void setGroups(Actor actor, Row person, Set<UUID> wanted) {
    var held = Set.of(person.groupIds());
    for (var id : held) if (!wanted.contains(id)) {
      var group = Group.find(db, id);
      Rules.check(actor, new Command.SetGroup(person.id(), person.orgId(), group.orgId()));
      db.sql("delete from group_member where user_id = ? and group_id = ?").params(person.id(), id).update();
      log.record(AuditLog.Kind.ACCESS, "Removed " + person.name() + " from " + group.name());
    }
    for (var id : wanted) if (!held.contains(id)) {
      var group = Group.find(db, id);
      Rules.check(actor, new Command.SetGroup(person.id(), person.orgId(), group.orgId()));
      db.sql("insert into group_member (org_id, group_id, user_id) values (?, ?, ?)").params(person.orgId(), id, person.id()).update();
      log.record(AuditLog.Kind.ACCESS, "Added " + person.name() + " to " + group.name());
    }
  }

  private Row row(UUID id) { return db.sql(ROWS + "where u.id = ?").param(id).query(this::map).optional().orElseThrow(NotFound::new); }

  private Row map(java.sql.ResultSet r, int n) throws java.sql.SQLException {
    return new Row(r.getObject("id", UUID.class), r.getObject("org_id", UUID.class), r.getString("name"), r.getString("email"), r.getString("status"),
      (String[]) r.getArray("roles").getArray(), (UUID[]) r.getArray("group_ids").getArray());
  }
}
