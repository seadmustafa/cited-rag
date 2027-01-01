package io.github.seadmustafa.citedrag.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.Harbour;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.client.RestTestClient;

/** From a token to a person. Threats T14 and T19, and the arrival rules of the prototype. */
class SignInTest extends Harbour {
  RestTestClient.ResponseSpec me(String token) { return call(token, HttpMethod.GET, "/api/me", null); }
  Map<String, Object> body(RestTestClient.ResponseSpec response) {
    return response.expectBody(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
  }
  String kari(Object org, String... roles) {
    return token("kari", t -> t.claim("email", "Kari@halden.example").claim("name", "Kari Lie").claim("organization", org).claim("roles", List.of(roles)));
  }

  static Stream<Arguments> wrongTokens() {
    return Stream.of(
      wrong("no token", null),
      wrong("not a token", "abc"),
      wrong("another realm", token("ines", t -> t.issuer("http://keycloak.test/realms/other"))),
      wrong("another application", token("ines", t -> t.audience("cited-rag-web"))),
      wrong("no audience", token("ines", t -> t.audience((String) null))),
      wrong("expired", token("ines", t -> t.expirationTime(Date.from(Instant.now().minusSeconds(120))))),
      wrong("signed with another key", sign(new JWTClaimsSet.Builder().issuer("http://keycloak.test/realms/cited-rag").audience("cited-rag-api").subject("keycloak-ines").expirationTime(Date.from(Instant.now().plusSeconds(60))).build(), key())));
  }
  static Arguments wrong(String what, String token) { return Arguments.of(what, token); }

  /** An answer is written by another thread than the one that took the question. If that still adds headers then, the connection breaks now and then. */
  @Test
  void theHeadersAreCompleteBeforeAnythingIsWritten(@Autowired @Qualifier("springSecurityFilterChain") jakarta.servlet.Filter security) throws Exception {
    var seen = new java.util.ArrayList<String>();
    var request = new MockHttpServletRequest("GET", "/actuator/health/readiness");
    request.setServletPath("/actuator/health/readiness");
    security.doFilter(request, new MockHttpServletResponse(), (_, response) -> seen.addAll(((jakarta.servlet.http.HttpServletResponse) response).getHeaderNames()));
    assertThat(seen).contains("X-Content-Type-Options", "X-Frame-Options", "Cache-Control");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void wrongTokens(String what, String token) {
    me(token).expectStatus().isUnauthorized().expectHeader().contentType("application/problem+json");
  }

  @Test
  void aKnownPersonIsMatchedOnceAndTheTokensRolesAreIgnored() {
    assertThat(body(me(token("ines", t -> t.claim("roles", List.of("admin", "operator"))))))
      .containsEntry("name", "Ines Dahl").containsEntry("organisation", "Halden Ferries").containsEntry("roles", List.of());
    // From now on the account decides, also when its address changes.
    assertThat(body(me(token("ines", t -> t.claim("email", "new@halden.example"))))).containsEntry("name", "Ines Dahl");
    // And another account with the old address is somebody else.
    me(token("ines", t -> t.subject("keycloak-somebody"))).expectStatus().isForbidden();
  }

  @Test
  void anAddressNobodyConfirmedMatchesNobody() {
    me(token("ines", t -> t.claim("email_verified", false))).expectStatus().isForbidden();
    assertThat(owner.sql("select count(*) from app_user where subject is not null").query(Integer.class).single()).isZero();
  }

  static Stream<Arguments> turnedAway() {
    return Stream.of(
      away("no organisation", t -> t.claim("organization", null)),
      away("an unknown organisation", t -> t.claim("organization", List.of("elsewhere"))),
      away("another organisation", t -> t.claim("organization", List.of("brygga"))),
      away("two organisations", t -> t.claim("organization", List.of("halden", "brygga"))),
      away("a stranger without an organisation who says they are an administrator", t -> t.claim("email", "x@x.example").claim("organization", null).claim("roles", List.of("admin"))));
  }
  static Arguments away(String what, Consumer<JWTClaimsSet.Builder> change) { return Arguments.of(what, change); }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void turnedAway(String what, Consumer<JWTClaimsSet.Builder> change) { me(token("ines", change)).expectStatus().isForbidden(); }

  @Test
  void aNewPersonStartsInTheFirstGroupWithTheRolesOfTheToken() {
    assertThat(body(me(kari(Map.of("halden", Map.of()), "owner", "operator"))))
      .containsEntry("name", "Kari Lie").containsEntry("roles", List.of("owner")).containsEntry("groupIds", List.of(id("staff").toString()));
    // The second time the token's roles count for nothing.
    assertThat(body(me(kari(List.of("halden"), "admin")))).containsEntry("roles", List.of("owner"));
    assertThat(list("jonas", "/api/audit")).singleElement().satisfies(e -> assertThat(e).containsEntry("actor", "Kari Lie").containsEntry("text", "Signed in for the first time"));
  }

  @Test
  void aNewPersonIsNeverAdministratorAndAuditor() { assertThat(body(me(kari(List.of("halden"), "auditor", "admin")))).containsEntry("roles", List.of("admin")); }

  @Test
  void anInvitationIsAcceptedByTheFirstSignIn() {
    owner.sql("insert into app_user (id, org_id, email, name, status) values (?, ?, 'kari@halden.example', 'K. Lie', 'invited')").params(id("kari"), id("halden")).update();
    owner.sql("insert into group_member (org_id, group_id, user_id) values (?, ?, ?)").params(id("halden"), id("crew"), id("kari")).update();
    assertThat(body(me(kari(List.of("halden"), "admin"))))
      .containsEntry("name", "Kari Lie").containsEntry("roles", List.of()).containsEntry("groupIds", List.of(id("crew").toString()));
    assertThat(list("jonas", "/api/audit")).singleElement().satisfies(e -> assertThat(e).containsEntry("text", "Accepted the invitation"));
  }

  @Test
  void aSuspendedPersonWithAValidTokenIsStopped() {
    get("ines", "/api/documents").expectStatus().isOk();
    patch("mira", "/api/admin/people/" + id("ines"), Map.of("status", "suspended")).expectStatus().isOk();
    assertThat(body(get("ines", "/api/documents").expectStatus().isForbidden())).containsEntry("detail", "This account is suspended.");
    get("per", "/api/me").expectStatus().isForbidden();
  }

  @Test
  void severalFirstRequestsAtOnceMakeOnePerson() throws Exception {
    var go = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(8)) {
      var calls = IntStream.range(0, 8).mapToObj(_ -> pool.submit(() -> { go.await(); return me(kari(List.of("halden"))).expectStatus().isOk(); })).toList();
      go.countDown();
      for (var call : calls) call.get();
    }
    assertThat(owner.sql("select count(*) from app_user where email ilike 'kari@%'").query(Integer.class).single()).isEqualTo(1);
  }
}
