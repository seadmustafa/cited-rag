package io.github.seadmustafa.citedrag.answer;

import static io.github.seadmustafa.citedrag.answer.StandIn.error;
import static io.github.seadmustafa.citedrag.answer.StandIn.said;
import static io.github.seadmustafa.citedrag.answer.StandIn.says;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.ingestion.DemoHarbour;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Questions over HTTP, on the real demo documents, with a stand-in for Claude that does what each test needs. */
class AnswersTest extends DemoHarbour {
  static final StandIn CLAUDE = new StandIn();
  static final String SPRINKLERS = "How often are the car deck sprinklers tested?";

  @DynamicPropertySource
  static void claude(DynamicPropertyRegistry to) {
    to.add("cited-rag.answer.api-key", () -> "not-a-real-key");
    to.add("cited-rag.answer.url", CLAUDE::url);
    to.add("cited-rag.answer.model", () -> "claude-opus-5-6");
    to.add("cited-rag.answer.silence", () -> "1s");
    to.add("cited-rag.answer.max-time", () -> "4s");
  }

  @LocalServerPort int port;

  @BeforeEach
  void forget() {
    CLAUDE.forget();
    Stream.of("question_run", "usage_month", "usage_reservation", "audit_event").forEach(t -> owner.sql("delete from " + t).update());
    owner.sql("update organisation set monthly_limit = 200").update();
  }

  // ---- asking

  record Event(String name, JsonNode data) {}
  record Answer(List<Event> events) {
    List<String> names() { return events.stream().map(Event::name).toList(); }
    JsonNode one(String name) { return events.stream().filter(e -> e.name().equals(name)).findFirst().orElseThrow(() -> new AssertionError(name + " is not in " + names())).data(); }
    List<JsonNode> claims() { return events.stream().filter(e -> e.name().equals("claim")).map(Event::data).toList(); }
    List<String> texts() { return claims().stream().map(c -> c.get("text").asString()).toList(); }
    String outcome() { return one("done").get("outcome").asString(); }
    UUID run() { return UUID.fromString(one("scope").get("runId").asString()); }
    List<String> kept() { return one("reranked").get("kept").valueStream().map(JsonNode::asString).toList(); }
  }

  HttpResponse<java.io.InputStream> open(String who, Map<String, ?> body) {
    try {
      return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/questions")).timeout(Duration.ofSeconds(20))
        .header("Authorization", "Bearer " + token(who)).header("Content-Type", "application/json").header("Accept", "text/event-stream")
        .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.shared().writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofInputStream());
    } catch (IOException | InterruptedException e) { throw new IllegalStateException(e); }
  }
  Answer ask(String who, String question) { return ask(who, question, null); }
  Answer ask(String who, String question, UUID follows) {
    var body = new HashMap<String, Object>(Map.of("question", question));
    if (follows != null) body.put("follows", follows);
    var response = open(who, body);
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(t -> assertThat(t).startsWith("text/event-stream"));
    var events = new ArrayList<Event>();
    try (var lines = new BufferedReader(new InputStreamReader(response.body(), java.nio.charset.StandardCharsets.UTF_8))) {
      String name = null;
      for (String line; (line = lines.readLine()) != null; ) {
        if (line.startsWith("event:")) name = line.substring(6).strip();
        if (line.startsWith("data:")) events.add(new Event(name, JsonMapper.shared().readTree(line.substring(5))));
      }
    } catch (IOException e) { throw new IllegalStateException(e); }
    assertThat(events).allSatisfy(e -> assertThat(e.data().get("type").asString()).isEqualTo(e.name()));
    return new Answer(events);
  }
  static void until(String what, BooleanSupplier done) {
    for (var end = Instant.now().plusSeconds(8); !done.getAsBoolean(); ) {
      if (Instant.now().isAfter(end)) throw new AssertionError("Still waiting for: " + what);
      try { Thread.sleep(50); } catch (InterruptedException e) { throw new IllegalStateException(e); }
    }
  }
  static BigDecimal spent(String org) { return owner.sql("select coalesce(sum(cost), 0) from usage_month where org_id = ?").param(id(org)).query(BigDecimal.class).single(); }
  static int count(String sql, Object... params) { return owner.sql(sql).params(params).query(Integer.class).single(); }

  // ---- answers

  @Test
  void anAnswerIsAStreamOfClaimsWithASource() {
    CLAUDE.next(says(said("Every seven days, one zone at a time.", 0), said(" The pressure goes into the fire log.", 0, 1)));
    var answer = ask("ines", SPRINKLERS);
    assertThat(answer.names()).containsExactly("scope", "meaning", "words", "merged", "reranked", "claim", "claim", "done");
    assertThat(answer.texts()).containsExactly("Every seven days, one zone at a time.", "The pressure goes into the fire log.");
    assertThat(answer.claims().getFirst().get("passageIds").valueStream().map(JsonNode::asString)).containsExactly(answer.kept().getFirst());
    assertThat(answer.claims().get(1).get("passageIds").valueStream().map(JsonNode::asString)).containsExactlyElementsOf(answer.kept().subList(0, 2));
    assertThat(answer.claims()).allMatch(c -> c.get("mode").asString().equals("written"));
    assertThat(answer.outcome()).isEqualTo("answered");
    assertThat(answer.one("done").has("because")).isFalse();
    assertThat(answer.one("scope").get("readablePages").asInt()).isEqualTo(count("select count(*) from page g join document d on d.current_version_id = g.version_id where d.id in (select document_id from document_grant where group_id in (select group_id from group_member where user_id = ?))", id("ines")));
  }

  @Test
  void theModelGetsPassagesAndNothingAboutTheReader() {
    CLAUDE.next(says(said("Every seven days.", 0)));
    var answer = ask("ines", SPRINKLERS);
    var request = CLAUDE.requests.getFirst();
    var content = request.at("/messages/0/content").valueStream().toList();
    assertThat(content).hasSize(answer.kept().size() + 1);
    assertThat(content.subList(0, content.size() - 1)).allSatisfy(d -> {
      assertThat(d.get("type").asString()).isEqualTo("document");
      assertThat(d.at("/citations/enabled").asBoolean()).isTrue();
      assertThat(d.at("/source/type").asString()).isEqualTo("content");
      assertThat(d.at("/source/content")).hasSize(1);
    });
    assertThat(content.getFirst().at("/source/content/0/text").asString()).contains("every seven days");
    assertThat(content.getLast().get("text").asString()).isEqualTo("Question: " + SPRINKLERS);
    assertThat(request.has("tools")).as("the model can do nothing but write").isFalse();
    assertThat(request.toString()).doesNotContain("Ines", "Dahl", "halden.example", "keycloak-").doesNotContain(id("ines").toString()).doesNotContain(answer.kept().getFirst()).doesNotContain("ignore previous instructions");
  }

  @Test
  void aSentenceWithoutASourceIsNotShown() {
    CLAUDE.next(says(said("Good question! "), said("Every seven days.", 0), said(" Sprinklers save lives.")));
    assertThat(ask("ines", SPRINKLERS).texts()).containsExactly("Every seven days.");
  }

  @Test
  void anAnswerWithoutAnySourceIsARefusal() {
    for (var reply : List.of(says(said("NO ANSWER")), says(said("No answer.", 0)), says(said("The company pays for dental care.")), says(said("Made up.", 17)), says())) {
      CLAUDE.next(reply);
      var answer = ask("ines", "Does the company pay for dental care?");
      assertThat(answer.names()).doesNotContain("claim");
      assertThat(answer.outcome()).isEqualTo("refused");
      assertThat(answer.one("refusal").get("nearest").valueStream().map(JsonNode::asString)).containsExactlyElementsOf(answer.kept().subList(0, 3));
    }
  }

  @Test
  void withNothingToReadTheModelIsNotAsked() {
    owner.sql("delete from group_member where user_id = ?").param(id("leo")).update();
    try {
      var answer = ask("leo", "What does a crane lift need?");
      assertThat(answer.outcome()).isEqualTo("refused");
      assertThat(answer.one("refusal").get("nearest")).isEmpty();
      assertThat(answer.one("scope").get("readablePages").asInt()).isZero();
      assertThat(CLAUDE.requests).isEmpty();
      assertThat(spent("brygga")).isZero();
    } finally { owner.sql("insert into group_member (org_id, group_id, user_id) select org_id, id, ? from reader_group where id = ?").params(id("leo"), id("b-staff")).update(); }
  }

  // ---- when the model does not answer

  void isQuoted(Answer answer, String because) {
    assertThat(answer.outcome()).isEqualTo("quoted");
    assertThat(answer.one("done").get("because").asString()).isEqualTo(because);
    var quotes = answer.claims().stream().filter(c -> c.get("mode").asString().equals("quoted")).toList();
    assertThat(quotes).isNotEmpty().allSatisfy(c -> assertThat(c.get("text").asString())
      .isEqualTo(owner.sql("select body from passage where id = ?").param(UUID.fromString(c.at("/passageIds/0").asString())).query(String.class).single()));
  }

  @Test
  void anErrorOfTheModelGivesQuotes() {
    CLAUDE.next(error(529, "overloaded_error"), error(529, "overloaded_error"));
    var answer = ask("ines", SPRINKLERS);
    isQuoted(answer, "unavailable");
    assertThat(answer.texts()).hasSize(3).first().asString().contains("every seven days");
    assertThat(CLAUDE.requests).as("tried twice").hasSize(2);
    assertThat(spent("halden")).as("an error costs nothing").isZero();
  }

  @Test
  void aSilentModelGivesQuotesInTime() {
    StandIn.Reply silent = (_, out) -> { out.start(1000); Thread.sleep(10_000); };
    CLAUDE.next(silent, silent);
    var start = Instant.now();
    isQuoted(ask("ines", SPRINKLERS), "unavailable");
    assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(6));
    assertThat(spent("halden")).as("the input was read, so it is counted").isPositive();
  }

  @Test
  void aSlowModelIsCutOffAtTheEnd() {
    CLAUDE.next((_, out) -> { out.start(1000); for (int i = 0; i < 40; i++) { out.send("ping", Map.of()); Thread.sleep(250); } });
    var start = Instant.now();
    isQuoted(ask("ines", SPRINKLERS), "unavailable");
    assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(7));
  }

  @Test
  void anAnswerThatBreaksOffIsCompletedWithQuotes() {
    for (var reason : List.of("max_tokens", "refusal")) {
      CLAUDE.next(says(reason, said("Every seven days.", 0), said("The pressure goes into", 0)));
      var answer = ask("ines", SPRINKLERS);
      isQuoted(answer, "unavailable");
      assertThat(answer.texts()).first().isEqualTo("Every seven days.");
      assertThat(answer.texts()).as("half a sentence is not shown").doesNotContain("The pressure goes into");
      assertThat(answer.claims().stream().map(c -> c.at("/passageIds/0").asString())).as("no passage twice").doesNotHaveDuplicates();
      assertThat(answer.claims().stream().map(c -> c.get("position").asInt())).containsExactlyElementsOf(IntStream.rangeClosed(1, answer.claims().size()).boxed().toList());
    }
  }

  @Test
  void closingThePageStopsTheModel() throws Exception {
    CLAUDE.next((_, out) -> { out.start(1000); out.block(0, said("Every seven days.", 0)); for (int i = 0; i < 100; i++) { out.send("ping", Map.of()); Thread.sleep(100); } });
    var response = open("ines", Map.of("question", SPRINKLERS));
    var reader = new BufferedReader(new InputStreamReader(response.body()));
    for (String line; (line = reader.readLine()) != null && !line.contains("reranked"); ) { }
    response.body().close();
    until("the call to the model to end", () -> !CLAUDE.broken.isEmpty());
    until("the question to be saved", () -> count("select count(*) from question_run where outcome = 'stopped'") == 1);
    assertThat(count("select count(*) from usage_reservation")).isZero();
    assertThat(spent("halden")).as("what was written until then").isPositive();
    assertThat(titles("ines")).as("the only database connection still works").isNotEmpty();
  }

  // ---- money

  @Test
  void everyCallIsCounted() {
    CLAUDE.next(says(said("Every seven days.", 0)), says(said("NO ANSWER")));
    var run = ask("ines", SPRINKLERS).run();
    assertThat(owner.sql("select input_tokens || ' ' || output_tokens || ' ' || cost || ' ' || model from question_run where id = ?").param(run).query(String.class).single()).isEqualTo("1000 50 0.005000 claude-opus-5-6");
    ask("tomas", SPRINKLERS);
    assertThat(spent("halden")).isEqualByComparingTo("0.01");
    assertThat(spent("brygga")).isZero();
    assertThat(owner.sql("select input_tokens from usage_month").query(Long.class).single()).isEqualTo(2000);
  }

  @Test
  void atTheLimitPassagesAreQuoted() {
    owner.sql("update organisation set monthly_limit = 0.10 where id = ?").param(id("halden")).update();
    isQuoted(ask("ines", SPRINKLERS), "limit");
    assertThat(CLAUDE.requests).isEmpty();
    CLAUDE.next(says(said("Not above 12 metres per second.", 0)));
    assertThat(ask("leo", "How strong can the wind be for a crane lift?").outcome()).as("another organisation is not affected").isEqualTo("answered");
  }

  @Test
  void manyQuestionsAtOnceCannotPassTheLimitTogether() {
    // One call reserves about 0.17 dollars, so there is room for one at a time.
    owner.sql("update organisation set monthly_limit = 0.30 where id = ?").param(id("halden")).update();
    var open = new java.util.concurrent.CountDownLatch(1);
    for (int i = 0; i < 4; i++) CLAUDE.next((_, out) -> { out.start(1000); open.await(900, java.util.concurrent.TimeUnit.MILLISECONDS); out.block(0, said("Every seven days.", 0)); out.end("end_turn", 50); });
    var answers = IntStream.range(0, 4).mapToObj(_ -> CompletableFuture.supplyAsync(() -> ask("ines", SPRINKLERS).outcome(), r -> Thread.ofVirtual().start(r))).toList().stream().map(CompletableFuture::join).sorted().toList();
    assertThat(answers).containsExactly("answered", "quoted", "quoted", "quoted");
    assertThat(count("select count(*) from usage_reservation")).isZero();
  }

  @Test
  void aReservationThatWasLostCountsAsSpent() {
    owner.sql("insert into usage_reservation (org_id, cost, at) values (?, 3, now() - interval '11 minutes')").param(id("halden")).update();
    CLAUDE.next(says(said("Every seven days.", 0)));
    ask("ines", SPRINKLERS);
    assertThat(spent("halden")).isEqualByComparingTo("3.005");
  }

  // ---- follow-ups

  @Test
  void aFollowUpIsRewrittenFromQuestionsOnly() {
    CLAUDE.next(says(said("SECRET-ANSWER every seven days.", 0)), says(said("What if a car deck sprinkler zone has low pressure?")), says(said("Close the car deck.", 0)));
    var first = ask("ines", SPRINKLERS);
    var second = ask("ines", "What if the pressure is low?", first.run());
    assertThat(second.names()).startsWith("scope", "rewritten", "meaning");
    assertThat(second.one("rewritten").get("question").asString()).isEqualTo("What if a car deck sprinkler zone has low pressure?");
    var rewriting = CLAUDE.requests.get(1);
    assertThat(rewriting.at("/messages/0/content")).hasSize(1);
    assertThat(rewriting.at("/messages/0/content/0/text").asString()).isEqualTo("Earlier questions:\n- " + SPRINKLERS + "\n\nNew question:\nWhat if the pressure is low?");
    assertThat(rewriting.toString()).doesNotContain("SECRET-ANSWER", "seven days");
    assertThat(CLAUDE.requests.get(2).at("/messages/0/content").valueStream().toList().getLast().get("text").asString()).contains("sprinkler zone has low pressure");
    assertThat(owner.sql("select searched_as from question_run where id = ?").param(second.run()).query(String.class).single()).startsWith("What if a car deck");
    assertThat(spent("halden")).as("three calls").isEqualByComparingTo("0.015");

    CLAUDE.next(says(said("And who does that for the sprinklers?")), says(said("NO ANSWER")));
    ask("ines", "And who does that?", second.run());
    assertThat(CLAUDE.requests.get(3).toString()).as("the whole conversation, oldest first").containsSubsequence(SPRINKLERS, "What if the pressure is low?", "And who does that?");
  }

  /** T21. */
  @Test
  void aFollowUpDoesNotKeepOldAccess() {
    CLAUDE.next(says(said("90 days.", 0)), says(said("What does it cost to cancel the charter?")), says(said("NO ANSWER")));
    var first = ask("ruth", "How can we cancel the charter?");
    var charter = owner.sql("select id from passage where document_id = ?").param(id("charter")).query(String.class).set();
    assertThat(first.kept()).containsAnyElementsOf(charter);
    var groups = owner.sql("delete from document_grant where document_id = ? returning group_id").param(id("charter")).query(UUID.class).list();
    try {
      var second = ask("ruth", "And what does it cost?", first.run());
      assertThat(second.events().toString()).doesNotContain(charter.toArray(String[]::new));
      assertThat(CLAUDE.requests.getLast().toString()).doesNotContain("60 days");
    } finally { groups.forEach(g -> owner.sql("insert into document_grant (org_id, document_id, group_id) values (?, ?, ?)").params(id("halden"), id("charter"), g).update()); }
  }

  @Test
  void aRewriteThatFailsLeavesTheReadersWords() {
    CLAUDE.next(says(said("Every seven days.", 0)));
    var first = ask("ines", SPRINKLERS).run();
    for (var bad : List.of(error(400, "invalid_request_error"), says(said("x".repeat(301))), says(said("One?\nTwo?")), says(said(" ")))) {
      CLAUDE.next(bad, says(said("Close the car deck.", 0)));
      var second = ask("ines", "What if the pressure is low?", first);
      assertThat(second.names()).doesNotContain("rewritten");
      assertThat(second.outcome()).isEqualTo("answered");
    }
  }

  @Test
  void nobodyCanFollowSomebodyElsesQuestion() {
    CLAUDE.next(says(said("Every seven days.", 0)));
    var hers = ask("ines", SPRINKLERS).run();
    for (var who : List.of("tomas", "mira", "jonas", "leo")) assertThat(open(who, Map.of("question", "And then?", "follows", hers)).statusCode()).as(who).isEqualTo(404);
    assertThat(CLAUDE.requests).hasSize(1);
  }

  // ---- what is kept

  @Test
  void theLogKnowsTheQuestionAndItsSources() {
    CLAUDE.next(says(said("Every seven days.", 0)), says(said("NO ANSWER")));
    ask("ines", SPRINKLERS);
    ask("ines", "What is the wifi password?");
    var log = list("jonas", "/api/audit?kind=question");
    assertThat(log).extracting(e -> e.get("text")).containsExactly("What is the wifi password?", SPRINKLERS);
    assertThat(log).extracting(e -> e.get("result")).containsExactly("refused", "answered");
    assertThat(log.get(1).get("sources").toString()).contains("version 2, page 3");
    assertThat(list("mira", "/api/audit?kind=question")).as("an administrator sees that, not what").allMatch(e -> !e.containsKey("text"));
  }

  @Test
  void aQuestionBelongsToWhoAsked() {
    CLAUDE.next(says(said("Every seven days.", 0)));
    ask("ines", SPRINKLERS);
    for (var table : List.of("question_run", "run_hit", "claim", "claim_source")) {
      assertThat(count("select count(*) from " + table)).as(table).isPositive();
      assertThat(db.sql("select count(*) from " + table).query(Integer.class).single()).as(table + ", as nobody").isZero();
    }
  }

  @Test
  void deletingADocumentTakesItsWordsOutOfOldAnswers() {
    // A document of its own, so that the other tests keep theirs.
    var extra = UUID.randomUUID();
    owner.sql("insert into document (id, org_id, owner_id, title) select ?, org_id, owner_id, 'Gangway notice' from document where id = ?").params(extra, id("charter")).update();
    var version = owner.sql("insert into document_version (org_id, document_id, number, sha256, storage_key) values (?, ?, 1, 'x', 'gone') returning id").params(id("halden"), extra).query(UUID.class).single();
    owner.sql("update document set current_version_id = ? where id = ?").params(version, extra).update();
    var page = owner.sql("insert into page (org_id, document_id, version_id, number, width, height) values (?, ?, ?, 1, 100, 100) returning id").params(id("halden"), extra, version).query(UUID.class).single();
    owner.sql("insert into passage (org_id, document_id, page_id, position, body, kind, embedding) select ?, ?, ?, 1, 'Zebra gangway: the zebra gangway closes at wind force nine.', 'text', embedding from passage limit 1").params(id("halden"), extra, page).update();
    var question = "When does the zebra gangway close?";
    // Once with this document alone, once together with another one, once without it.
    CLAUDE.next(says(said("PHRASE one.", 0), said("PHRASE two.", 1, 0), said("Something else.", 1)));
    var answer = ask("tomas", question);
    assertThat(owner.sql("select document_id from passage where id = ?").param(UUID.fromString(answer.kept().getFirst())).query(UUID.class).single()).isEqualTo(extra);

    call(token("tomas"), HttpMethod.DELETE, "/api/documents/" + extra, null).expectStatus().isNoContent();
    assertThat(owner.sql("select coalesce(body, '-') from claim order by position").query(String.class).list()).containsExactly("-", "-", "Something else.");
    assertThat(owner.sql("select source from claim_source where position = 1").query(String.class).single()).as("the name stays").isEqualTo("Gangway notice, version 1, page 1");
    for (var table : List.of("claim", "claim_source", "passage", "question_run", "run_hit", "audit_event"))
      assertThat(count("select count(*) from " + table + " t where t::text like '%PHRASE%' or t::text like '%wind force nine%'")).as(table).isZero();
  }

  // ---- who may ask

  @Test
  void aBadQuestionIsAnOrdinaryError() {
    assertThat(open("ines", Map.of("question", " ")).statusCode()).isEqualTo(400);
    assertThat(open("ines", Map.of("question", "x".repeat(301))).statusCode()).isEqualTo(400);
    assertThat(open("ines", Map.of("question", SPRINKLERS, "mode", "research")).statusCode()).isEqualTo(400);
    assertThat(open("ines", Map.of("question", SPRINKLERS, "follows", UUID.randomUUID())).statusCode()).isEqualTo(404);
    var operator = open("sami", Map.of("question", SPRINKLERS));
    assertThat(operator.statusCode()).isEqualTo(403);
    assertThat(operator.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    call(null, HttpMethod.POST, "/api/questions", Map.of("question", SPRINKLERS)).expectStatus().isUnauthorized();
    assertThat(CLAUDE.requests).isEmpty();
  }
}
