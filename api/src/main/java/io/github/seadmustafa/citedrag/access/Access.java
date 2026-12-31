package io.github.seadmustafa.citedrag.access;

import io.github.seadmustafa.citedrag.audit.AuditLog;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The only way to the data. Finds the signed-in person and names them to the database for one
 * transaction. A query outside {@link #withActor} runs as nobody and gets no rows.
 */
@Component
public class Access {
  private final JdbcClient db;
  private final AuditLog log;
  private final TransactionTemplate transaction;

  Access(JdbcClient db, AuditLog log, PlatformTransactionManager transactions) {
    this.db = db;
    this.log = log;
    this.transaction = new TransactionTemplate(transactions);
  }

  public <T> T withActor(Function<Actor, T> work) {
    if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken signedIn))
      throw new IllegalStateException("Nobody is signed in");
    var who = Identity.of(signedIn.getToken());
    return transaction.execute(_ -> work.apply(enter(who)));
  }

  private record Person(UUID id, UUID orgId, String orgAlias, boolean orgActive, String status, boolean linked) {}

  private Actor enter(Identity who) {
    var known = find(who);
    if (known.isEmpty()) {
      var created = create(who);
      if (created != null) {
        // Read again: the organisation and roles now come from our tables, like for everybody else.
        var actor = become(find(who).orElseThrow());
        log.record(AuditLog.Kind.ACCESS, "Signed in for the first time");
        return actor;
      }
      // Two first requests at once: the other one has just created this person.
      known = find(who);
    }
    var person = known.orElseThrow(() -> new Refused("No organisation here knows this account."));
    if (!Objects.equals(person.orgAlias(), who.org())) throw new Refused("This account belongs to another organisation.");
    if (person.status().equals("suspended")) throw new Refused("This account is suspended.");
    if (!person.orgActive()) throw new Refused("This organisation is suspended.");
    if (person.linked()) return become(person);

    var linked = db.sql("select sign_in_link(?, ?, ?)").params(person.id(), who.subject(), who.name()).query(Boolean.class).single();
    // Another first request may have linked this account while we waited. Anybody else's is refused.
    if (!linked && !find(who).map(p -> p.linked() && p.status().equals("active")).orElse(false)) throw new Refused("No organisation here knows this account.");
    var actor = become(person);
    if (linked && person.status().equals("invited")) log.record(AuditLog.Kind.ACCESS, "Accepted the invitation");
    return actor;
  }

  private Optional<Person> find(Identity who) {
    return db.sql("select * from sign_in_find(?, ?)").params(who.subject(), who.email()).query(Person.class).optional();
  }

  private UUID create(Identity who) {
    if (who.email() == null) return null;
    return db.sql("select sign_in_create(?, ?, ?, ?, ?)")
      .params(who.subject(), who.email(), who.name(), who.org(), who.roles().toArray(String[]::new)).query(UUID.class).optional().orElse(null);
  }

  /** The third argument, true, makes both settings end with the transaction. A pooled connection carries nobody over. */
  private Actor become(Person person) {
    db.sql("select set_config('app.user_id', ?, true), set_config('app.org_id', ?, true)")
      .params(person.id().toString(), person.orgId() == null ? "" : person.orgId().toString()).query().singleRow();
    var roles = EnumSet.noneOf(Role.class);
    db.sql("select role from user_role where user_id = ?").param(person.id()).query(String.class).list().forEach(r -> roles.add(Role.of(r)));
    return new Actor(person.id(), person.orgId(), roles);
  }
}
