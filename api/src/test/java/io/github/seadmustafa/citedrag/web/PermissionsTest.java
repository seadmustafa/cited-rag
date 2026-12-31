package io.github.seadmustafa.citedrag.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.Harbour;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;

/** What each person can do and see through the API. */
class PermissionsTest extends Harbour {
  static final String CHARTER = "Charter Agreement, MV Skarven";
  static String person(String who) { return "/api/admin/people/" + id(who); }
  static List<String> ids(String... names) { return java.util.Arrays.stream(names).map(n -> id(n).toString()).toList(); }
  String detail(org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec response) { return new String(response.expectBody().returnResult().getResponseBody(), java.nio.charset.StandardCharsets.UTF_8); }
  List<Object> log() { return list("jonas", "/api/audit").stream().map(e -> e.get("actor") + ": " + e.get("text")).map(Object.class::cast).toList(); }

  @Test
  void theTwoOrganisationsDoNotSeeEachOther() {
    assertThat(titles("leo")).containsExactly("Dock Prices 2026", "Yard Safety Rules");
    assertThat(titles("jonas")).containsExactly("Crew Handbook", "Incident Report 25-014", "Passenger Rights Policy");
    assertThat(list("anja", "/api/admin/people")).extracting(p -> p.get("name")).containsExactly("Anja Moen", "Leo Strand");
    assertThat(list("anja", "/api/admin/documents")).hasSize(3);
    assertThat(list("mira", "/api/admin/documents")).hasSize(8);
  }

  @ParameterizedTest(name = "{0} {1} gives {2}")
  @CsvSource({
    "ines,/api/admin/people,403", "tomas,/api/admin/people,403", "jonas,/api/admin/people,403", "sami,/api/admin/people,403", "mira,/api/admin/people,200",
    "ines,/api/admin/documents,403", "jonas,/api/admin/documents,403", "sami,/api/admin/documents,403",
    "ines,/api/audit,403", "tomas,/api/audit,403", "jonas,/api/audit,200", "mira,/api/audit?kind=access,200", "sami,/api/audit,200", "jonas,/api/audit?limit=0,400",
    "ines,/api/platform/organisations,403", "mira,/api/platform/organisations,403", "sami,/api/platform/organisations,200", "sami,/api/documents,200"})
  void eachRoleReachesItsOwnScreens(String who, String path, int status) { get(who, path).expectStatus().isEqualTo(status); }

  // ---- an administrator manages access and cannot read

  @Test
  void aChangeOfGroupsAppliesToTheNextRequest() {
    assertThat(titles("ines")).doesNotContain(CHARTER);
    patch("mira", person("ines"), Map.of("groupIds", ids("staff", "crew", "fleet"))).expectStatus().isOk();
    assertThat(titles("ines")).contains(CHARTER);
    patch("mira", person("ines"), Map.of("groupIds", ids("staff", "crew"))).expectStatus().isOk();
    assertThat(titles("ines")).doesNotContain(CHARTER);
    assertThat(log()).containsExactly("Mira Holt: Removed Ines Dahl from Fleet office", "Mira Holt: Added Ines Dahl to Fleet office");
  }

  @Test
  void noAdministratorCanOpenADocumentForThemselves() {
    for (var change : List.of(Map.of("groupIds", ids("staff", "legal")), Map.of("roles", List.of("owner")), Map.of("status", "active")))
      assertThat(detail(patch("mira", person("mira"), change).expectStatus().isForbidden())).contains("You cannot change your own access");
    grant("mira", "charter", "staff").expectStatus().isNotFound();
    grant("mira", "handbook", "staff").expectStatus().isForbidden();
    // Anja is an administrator and an owner. That opens her own documents and nothing else.
    patch("anja", person("anja"), Map.of("groupIds", ids("b-staff"))).expectStatus().isForbidden();
    assertThat(titles("mira")).hasSize(3);
    assertThat(log()).isEmpty();
  }

  @Test
  void aRoleAloneOpensNoDocument() {
    var before = titles("ines");
    patch("mira", person("ines"), Map.of("roles", List.of("owner", "admin"))).expectStatus().isOk();
    assertThat(titles("ines")).isEqualTo(before);
  }

  @Test
  void administratorAndAuditorAreExchangedButNeverCombined() {
    assertThat(detail(patch("mira", person("jonas"), Map.of("roles", List.of("auditor", "admin"))).expectStatus().isForbidden())).contains("both administrator and auditor");
    patch("mira", person("jonas"), Map.of("roles", List.of("admin"))).expectStatus().isOk();
    patch("mira", person("ines"), Map.of("roles", List.of("operator"))).expectStatus().isForbidden();
  }

  @Test
  void aChangeThatFailsHalfwayLeavesNothingBehind() {
    // The role is allowed and written first. The group belongs to the other organisation.
    patch("mira", person("ines"), Map.of("roles", List.of("owner"), "groupIds", ids("staff", "b-sales"))).expectStatus().isNotFound();
    assertThat(list("mira", "/api/admin/people")).filteredOn(p -> p.get("name").equals("Ines Dahl")).singleElement().satisfies(p -> assertThat(p.get("roles")).isEqualTo(List.of()));
    assertThat(log()).isEmpty();
  }

  @Test
  void aPersonElsewhereLooksLikeOneWhoDoesNotExist() {
    var elsewhere = detail(patch("mira", person("leo"), Map.of("status", "suspended")).expectStatus().isNotFound());
    var nobody = detail(patch("mira", person("nobody"), Map.of("status", "suspended")).expectStatus().isNotFound());
    assertThat(elsewhere.replace(id("leo").toString(), "")).isEqualTo(nobody.replace(id("nobody").toString(), ""));
  }

  @Test
  void aSuspendedPersonCanComeBack() {
    patch("mira", person("ines"), Map.of("status", "suspended")).expectStatus().isOk();
    // She never signed in, so she is invited again.
    assertThat(detail(patch("mira", person("ines"), Map.of("status", "active")).expectStatus().isOk())).contains("invited");
    get("ines", "/api/me").expectStatus().isOk();
  }

  // ---- an owner decides who opens a document

  @Test
  void onlyTheOwnerOpensADocument() {
    grant("tomas", "charter", "fleet", "legal", "crew").expectStatus().isNoContent();
    assertThat(titles("ines")).contains(CHARTER);
    grant("tomas", "charter").expectStatus().isNoContent();
    assertThat(titles("ines")).doesNotContain(CHARTER);
    assertThat(titles("ruth")).doesNotContain(CHARTER);
    assertThat(titles("tomas")).as("an owner always reads their own").contains(CHARTER);
    assertThat(log()).contains("Tomas Berg: Opened “" + CHARTER + "” to Crew").hasSize(4);

    grant("ruth", "handbook", "legal").expectStatus().isForbidden();
    grant("ruth", "pay", "legal").expectStatus().isNotFound();
    grant("tomas", "manual", "b-staff").expectStatus().isNotFound();
  }

  @Test
  void anOwnerWithoutTheRoleReadsButNoLongerDecides() {
    patch("mira", person("tomas"), Map.of("roles", List.of())).expectStatus().isOk();
    assertThat(titles("tomas")).contains(CHARTER);
    grant("tomas", "charter", "staff").expectStatus().isForbidden();
  }

  @Test
  void aHiddenDocumentAndAMissingOneGiveTheSameAnswer() {
    var hidden = detail(grant("ines", "charter", "staff").expectStatus().isNotFound());
    var missing = detail(grant("ines", "no-such-document", "staff").expectStatus().isNotFound());
    assertThat(hidden.replace(id("charter").toString(), "")).isEqualTo(missing.replace(id("no-such-document").toString(), ""));
  }

  // ---- the operator sees numbers

  @Test
  void theOperatorSuspendsAnOrganisationWithoutSeeingInside() {
    assertThat(list("sami", "/api/platform/organisations")).extracting(o -> List.of(o.get("name"), o.get("people"), o.get("pages")))
      .containsExactly(List.of("Brygga Boatyard", 2, 4), List.of("Halden Ferries", 7, 21));
    patch("sami", "/api/platform/organisations/" + id("halden"), Map.of("active", false, "monthlyLimit", 150)).expectStatus().isOk();
    assertThat(detail(get("ines", "/api/documents").expectStatus().isForbidden())).contains("This organisation is suspended.");
    get("leo", "/api/documents").expectStatus().isOk();
    assertThat(list("sami", "/api/audit")).extracting(e -> e.get("text")).containsExactly("Set the monthly limit of Halden Ferries to $150", "Suspended the organisation Halden Ferries");
    patch("mira", "/api/platform/organisations/" + id("brygga"), Map.of("active", false)).expectStatus().isForbidden();
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"status\":\"invited\"}", "{\"roles\":[\"king\"]}", "{\"groupIds\":[null]}", "nonsense"})
  void aChangeThatMakesNoSenseIsRefused(String body) {
    raw(token("mira"), person("ines"), body).expectStatus().isBadRequest();
  }
}
