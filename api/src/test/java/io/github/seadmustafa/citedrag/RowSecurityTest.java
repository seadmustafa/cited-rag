package io.github.seadmustafa.citedrag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Threats T1, T2, T11 and T13 against the database alone. These tests send SQL that a bug in the
 * application could send, on the application's own connection. No Java rule stands in the way.
 */
class RowSecurityTest extends Harbour {
  @Autowired PlatformTransactionManager transactions;

  <T> T as(String who, String org, Supplier<T> work) {
    return new TransactionTemplate(transactions).execute(status -> {
      db.sql("select set_config('app.user_id', ?, true), set_config('app.org_id', ?, true)").params(who == null ? "" : id(who).toString(), org == null ? "" : id(org).toString()).query().singleRow();
      try { return work.get(); } finally { status.setRollbackOnly(); }
    });
  }
  List<String> passages() { return db.sql("select distinct d.title from passage p left join document d on d.id = p.document_id order by 1").query(String.class).list(); }
  int count(String table) { return db.sql("select count(*) from " + table).query(Integer.class).single(); }
  int change(String sql, Object... values) { return db.sql(sql).params(values).update(); }

  // ---- T1: a query without a filter

  @ParameterizedTest(name = "{0} reads {2} documents")
  @CsvSource({"ines,halden,5", "tomas,halden,7", "ruth,halden,5", "elin,halden,4", "jonas,halden,3", "mira,halden,3", "anja,brygga,3", "leo,brygga,2"})
  void aQueryThatForgetsItsFilterGetsNoHiddenRow(String who, String org, int documents) {
    as(who, org, () -> {
      assertThat(passages()).hasSize(documents).doesNotContainNull();
      assertThat(count("document")).isEqualTo(documents);
      assertThat(db.sql("select count(distinct document_id) from page").query(Integer.class).single()).isEqualTo(documents);
      assertThat(db.sql("select count(distinct document_id) from document_version").query(Integer.class).single()).isEqualTo(documents);
      return null;
    });
  }

  @Test
  void theAdministratorCannotReadTheCharterButTheLawyerCan() {
    assertThat(as("mira", "halden", this::passages)).doesNotContain("Charter Agreement, MV Skarven", "Board Minutes, October 2025", "Pay Bands 2026");
    assertThat(as("ruth", "halden", this::passages)).contains("Charter Agreement, MV Skarven", "Board Minutes, October 2025");
  }

  @ParameterizedTest
  @ValueSource(strings = {"organisation", "app_user", "user_role", "reader_group", "group_member", "document", "document_version", "page", "passage", "passage_box", "document_grant", "ingestion_job", "admin_document", "platform_organisation", "visible_log"})
  void withoutAPersonThereIsNothing(String table) {
    assertThat(count(table)).isZero();
    assertThat(as(null, "halden", () -> count(table))).as("only an organisation").isZero();
    assertThat(as("ruth", null, () -> count(table))).as("only a person").isZero();
    assertThat(as("per", "halden", () -> count(table))).as("a suspended person").isZero();
    assertThat(as("anja", "halden", () -> count(table))).as("a person in the wrong organisation").isZero();
  }

  @Test
  void theOperatorReadsNoDocument() {
    as("sami", null, () -> {
      for (var table : List.of("document", "document_version", "page", "passage", "document_grant", "reader_group", "admin_document")) assertThat(count(table)).as(table).isZero();
      assertThat(count("platform_organisation")).isEqualTo(2);
      return null;
    });
  }

  @Test
  void everyTableHasForcedRowSecurity() {
    assertThat(owner.sql("""
      select relname from pg_class where relnamespace = 'public'::regnamespace and relkind = 'r'
        and relname <> 'flyway_schema_history' and not (relrowsecurity and relforcerowsecurity)
      """).query(String.class).list()).isEmpty();
    assertThat(owner.sql("select rolbypassrls or rolsuper from pg_roles where rolname = 'app_reader'").query(Boolean.class).single()).isFalse();
  }

  @Test
  void theApiCallsOnlyTheFunctionsItNeeds() {
    assertThat(owner.sql("""
      select p.proname from pg_proc p where p.pronamespace = 'public'::regnamespace and p.prosecdef
        and has_function_privilege('app_reader', p.oid, 'execute') order by 1
      """).query(String.class).list()).containsExactly("app_active", "app_document_people", "app_has_role", "app_owns", "audit_question", "audit_record", "sign_in_create", "sign_in_find", "sign_in_link", "usage_reserve", "usage_settle");
  }

  @Test
  void theWorkerSeesOneOrganisationAndNoPeople() {
    var worker = JdbcClient.create(new org.springframework.jdbc.datasource.SingleConnectionDataSource(ownerUrl(), "app_ingest", "ingest-local-only", true));
    assertThat(worker.sql("select count(*) from document").query(Integer.class).single()).isZero();
    worker.sql("select set_config('app.org_id', ?, false)").param(id("brygga").toString()).query().singleRow();
    assertThat(worker.sql("select count(*) from document").query(Integer.class).single()).isEqualTo(3);
    for (var sql : List.of("select * from app_user", "select * from group_member", "delete from document", "update document set owner_id = owner_id", "insert into group_member values (null, null, null)"))
      assertThatThrownBy(() -> worker.sql(sql).update()).as(sql).hasMessageContaining("permission denied");
    assertThatThrownBy(() -> worker.sql("insert into document (org_id, owner_id, title) values (?, ?, 'x')").params(id("halden"), id("ines")).update()).hasMessageContaining("row-level security");
  }

  // ---- T2: a reused connection

  @Test
  void aReusedConnectionCarriesNobody() {
    Supplier<Integer> connection = () -> db.sql("select pg_backend_pid()").query(Integer.class).single();
    int first = as("ruth", "halden", () -> { assertThat(count("passage")).isPositive(); return connection.get(); });
    assertThat(connection.get()).as("the same connection").isEqualTo(first);
    assertThat(count("passage")).isZero();
    assertThat(as("leo", "brygga", this::passages)).containsExactly("Dock Prices 2026", "Yard Safety Rules");
  }

  // ---- T11: two organisations

  @Test
  void aGrantAcrossOrganisationsCannotBeStoredEvenByTheOwnerOfTheTables() {
    for (var org : List.of("halden", "brygga"))
      assertThatThrownBy(() -> owner.sql("insert into document_grant (org_id, document_id, group_id) values (?, ?, ?)").params(id(org), id("charter"), id("b-staff")).update())
        .isInstanceOf(DataAccessException.class).hasMessageContaining("foreign key");
    assertThatThrownBy(() -> owner.sql("insert into group_member (org_id, group_id, user_id) values (?, ?, ?)").params(id("halden"), id("staff"), id("leo")).update())
      .isInstanceOf(DataAccessException.class).hasMessageContaining("foreign key");
  }

  @Test
  void aGenerousPolicyAddedLaterStillStopsAtTheOrganisation() {
    owner.sql("create policy mistake on document for select to app_reader using (true)").update();
    try {
      assertThat(as("mira", "halden", () -> count("document"))).isEqualTo(8);
      assertThat(as("leo", "brygga", () -> count("document"))).isEqualTo(3);
    } finally { owner.sql("drop policy mistake on document").update(); }
  }

  @Test
  void suspendingAnOrganisationClosesItAtOnce() {
    owner.sql("update organisation set active = false where alias = 'halden'").update();
    assertThat(as("ruth", "halden", () -> count("passage"))).isZero();
    assertThat(as("leo", "brygga", () -> count("passage"))).isPositive();
  }

  // ---- T13: people who help themselves

  @ParameterizedTest(name = "{0}: {2}")
  @CsvSource(delimiter = '|', textBlock = """
    mira | halden | insert into group_member (org_id, group_id, user_id) values (md5('halden')::uuid, md5('legal')::uuid, md5('mira')::uuid)
    mira | halden | insert into user_role (user_id, org_id, role) values (md5('mira')::uuid, md5('halden')::uuid, 'owner')
    mira | halden | insert into user_role (user_id, org_id, role) values (md5('ines')::uuid, null, 'operator')
    mira | halden | insert into document_grant (org_id, document_id, group_id) values (md5('halden')::uuid, md5('minutes')::uuid, md5('staff')::uuid)
    mira | halden | insert into group_member (org_id, group_id, user_id) values (md5('brygga')::uuid, md5('b-sales')::uuid, md5('leo')::uuid)
    tomas | halden | insert into document_grant (org_id, document_id, group_id) values (md5('halden')::uuid, md5('minutes')::uuid, md5('fleet')::uuid)
    tomas | halden | insert into group_member (org_id, group_id, user_id) values (md5('halden')::uuid, md5('legal')::uuid, md5('tomas')::uuid)
    ines | halden | insert into user_role (user_id, org_id, role) values (md5('ines')::uuid, md5('halden')::uuid, 'admin')
    sami | | insert into group_member (org_id, group_id, user_id) values (md5('halden')::uuid, md5('legal')::uuid, md5('ines')::uuid)
    """)
  void addingRightsIsStopped(String who, String org, String sql) {
    assertThatThrownBy(() -> as(who, org, () -> change(sql))).isInstanceOf(DataAccessException.class).hasMessageContaining("row-level security");
  }

  @Test
  void changingWhatYouMayNotTouchChangesNothing() {
    as("mira", "halden", () -> {
      assertThat(change("update app_user set status = 'active' where id = ?", id("mira"))).isZero();
      assertThat(change("delete from user_role where user_id = ?", id("mira"))).isZero();
      assertThat(change("update organisation set monthly_limit = 9999")).isZero();
      assertThat(change("delete from document_grant")).isZero();
      assertThat(change("update app_user set status = 'suspended'")).as("everybody in the organisation but herself").isEqualTo(6);
      return null;
    });
    as("ines", "halden", () -> {
      assertThat(change("update app_user set status = 'suspended'")).isZero();
      assertThat(change("delete from group_member")).isZero();
      return null;
    });
  }

  @Test
  void administratorAndAuditorAreNeverOnePerson() {
    assertThatThrownBy(() -> as("mira", "halden", () -> change("insert into user_role (user_id, org_id, role) values (?, ?, 'admin')", id("jonas"), id("halden"))))
      .isInstanceOf(DataAccessException.class).hasMessageContaining("user_role_separate_idx");
  }

  // ---- the log

  @ParameterizedTest
  @ValueSource(strings = {"update audit_event set text = 'nothing happened'", "delete from audit_event", "truncate audit_event", "select * from audit_event",
    "insert into audit_event (actor_id, kind, text) values (md5('ines')::uuid, 'access', 'It was Ines')", "set role app_log", "set role app_definer"})
  void nobodyTouchesTheLogDirectly(String sql) {
    assertThatThrownBy(() -> as("mira", "halden", () -> { db.sql(sql).update(); return null; })).isInstanceOf(DataAccessException.class).hasMessageContaining("permission denied");
  }

  @Test
  void aQuestionInTheLogIsReadableForTheAuditorOnly() {
    owner.sql("insert into audit_event (org_id, actor_id, kind, text, result, sources) values (?, ?, 'question', 'What does a captain earn?', 'Refused', '{Pay bands}')").params(id("halden"), id("ines")).update();
    var query = "select text || array_to_string(sources, ',') from visible_log";
    assertThat(as("jonas", "halden", () -> db.sql(query).query(String.class).list())).containsExactly("What does a captain earn?Pay bands");
    assertThat(as("mira", "halden", () -> db.sql(query).query(String.class).list())).hasSize(1).containsOnlyNulls();
    assertThat(as("ines", "halden", () -> count("visible_log"))).isZero();
    assertThat(as("anja", "brygga", () -> count("visible_log"))).isZero();
    assertThat(as("sami", null, () -> count("visible_log"))).isZero();
  }
}
