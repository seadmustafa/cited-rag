package io.github.seadmustafa.citedrag.answer;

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
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Asks over HTTP, on the real demo documents, with a stand-in for Claude that does what each test needs. */
abstract class Asking extends DemoHarbour {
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
    return ask(who, body);
  }
  Answer ask(String who, Map<String, ?> body) {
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
    everyPassageIsPlacedFirst(events);
    return new Answer(events);
  }
  /** A reader who sees an id must already know which page it is on. */
  private static void everyPassageIsPlacedFirst(List<Event> events) {
    var placed = new java.util.HashSet<String>();
    for (var e : events) {
      if (e.name().equals("passages")) for (var p : e.data().get("passages")) assertThat(placed.add(p.get("id").asString())).as("placed once").isTrue();
      for (var field : List.of("hits", "kept", "passageIds", "nearest")) for (var id : e.data().path(field)) assertThat(placed).contains(id.isObject() ? id.get("passageId").asString() : id.asString());
    }
  }
  static void until(String what, BooleanSupplier done) {
    for (var end = Instant.now().plusSeconds(8); !done.getAsBoolean(); ) {
      if (Instant.now().isAfter(end)) throw new AssertionError("Still waiting for: " + what);
      try { Thread.sleep(50); } catch (InterruptedException e) { throw new IllegalStateException(e); }
    }
  }
  static BigDecimal spent(String org) { return owner.sql("select coalesce(sum(cost), 0) from usage_month where org_id = ?").param(id(org)).query(BigDecimal.class).single(); }
  static int count(String sql, Object... params) { return owner.sql(sql).params(params).query(Integer.class).single(); }
}
