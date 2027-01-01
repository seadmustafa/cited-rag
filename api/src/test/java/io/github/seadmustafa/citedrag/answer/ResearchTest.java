package io.github.seadmustafa.citedrag.answer;

import static io.github.seadmustafa.citedrag.answer.StandIn.error;
import static io.github.seadmustafa.citedrag.answer.StandIn.said;
import static io.github.seadmustafa.citedrag.answer.StandIn.says;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** One question, several steps. */
class ResearchTest extends Asking {
  static final String CHARTER = "What does it cost to cancel the charter, and does the company pay for dental care?";
  static final String FEE = "What does it cost to cancel the charter of MV Skarven?", DENTAL = "Does the company pay for dental care?";

  @BeforeEach
  @Override
  void forget() { super.forget(); }

  Answer research(String who, String question) { return ask(who, Map.of("question", question, "mode", "research")); }
  static List<JsonNode> steps(Answer answer) { return answer.events().stream().filter(e -> e.name().equals("steps")).map(Event::data).toList().getLast().get("steps").valueStream().toList(); }
  static List<String> states(Answer answer) { return steps(answer).stream().map(s -> s.get("state").asString()).toList(); }
  static String asked(JsonNode request) { return request.at("/messages/0/content").valueStream().toList().getLast().get("text").asString(); }
  static UUID clause(String start) { return owner.sql("select id from passage where document_id = ? and heading_path like '%' || ? || '%'").params(id("charter"), start).query(UUID.class).single(); }
  /** Cites the passage with these words, wherever the search has put it. */
  static StandIn.Reply citing(String text, String words) {
    return (exchange, out) -> {
      var documents = CLAUDE.requests.getLast().at("/messages/0/content").valueStream().filter(c -> c.get("type").asString().equals("document")).map(JsonNode::toString).toList();
      int place = IntStream.range(0, documents.size()).filter(i -> documents.get(i).contains(words)).findFirst().orElseThrow();
      says(said(text, place)).to(exchange, out);
    };
  }

  @Test
  void aHardQuestionIsAnsweredStepByStepWithItsGaps() {
    CLAUDE.next(says(said(FEE + "\n" + DENTAL)), citing("The fee is 60 days of hire.", "60 days"), says(said("NO ANSWER")), says(said("The Owner pays the price last invoiced.", 0)));
    var answer = research("ruth", CHARTER);
    assertThat(answer.names()).filteredOn(n -> !n.equals("passages")).containsExactly("scope", "steps", "steps", "meaning", "words", "merged", "reranked", "claim", "steps", "steps", "meaning", "words", "merged", "reranked", "steps", "steps", "claim", "steps", "done");
    assertThat(steps(answer)).extracting(s -> s.get("question").asString()).containsExactly(FEE, DENTAL, "Read clause 5");
    assertThat(states(answer)).as("the gap stays visible").containsExactly("found", "nothing", "found");
    assertThat(steps(answer).get(2).get("because").asString()).isEqualTo("Clause 11 refers to it");
    assertThat(steps(answer).get(0).has("because")).isFalse();
    assertThat(answer.claims()).extracting(c -> c.get("step").asInt()).containsExactly(1, 3);
    assertThat(answer.claims().getLast().at("/passageIds/0").asString()).isEqualTo(clause("5. Fuel").toString());
    assertThat(answer.outcome()).isEqualTo("answered");

    assertThat(CLAUDE.requests).hasSize(4);
    var last = CLAUDE.requests.getLast();
    assertThat(last.at("/messages/0/content")).as("only that clause, and the question").hasSize(2);
    assertThat(asked(last)).contains("clause 5", FEE);
    assertThat(spent("halden")).as("four calls").isEqualByComparingTo("0.02");
  }

  @Test
  void thePlannerSeesTheQuestionAndNoDocument() {
    CLAUDE.next(says(said(FEE)), says(said("NO ANSWER")));
    research("ruth", CHARTER);
    var planning = CLAUDE.requests.getFirst();
    assertThat(planning.at("/messages/0/content")).hasSize(1);
    assertThat(asked(planning)).isEqualTo(CHARTER);
    assertThat(planning.toString()).doesNotContain("document\"", "90 days", "Ruth");
  }

  @Test
  void noRunPassesSixSteps() {
    // One clause that sends its reader to five others, which is more than there is room for.
    var eleven = clause("11. Cancellation");
    var body = owner.sql("select body from passage where id = ?").param(eleven).query(String.class).single();
    owner.sql("update passage set body = body || ' See clauses 1, 2, 6, 12 and 14.' where id = ?").param(eleven).update();
    try {
      CLAUDE.next(says(said(FEE + "\nWhat is the hire?\n" + DENTAL + "\nWhich law applies?")), citing("60 days.", "60 days"));
      for (int i = 0; i < 10; i++) CLAUDE.next(says(said("NO ANSWER")));
      var answer = research("ruth", CHARTER);
      assertThat(steps(answer)).hasSize(6).extracting(s -> s.get("question").asString()).endsWith("Read clause 5", "Read clause 1");
      assertThat(CLAUDE.requests).as("one plan and six steps").hasSize(7);
    } finally { owner.sql("update passage set body = ? where id = ?").params(body, eleven).update(); }
  }

  @Test
  void aReferenceNeverLeavesWhatTheReaderMaySee() {
    var five = clause("5. Fuel");
    owner.sql("update passage set suspicious = true where id = ?").param(five).update();
    try {
      CLAUDE.next(says(said(FEE)), citing("60 days.", "60 days"));
      var answer = research("ruth", CHARTER);
      assertThat(steps(answer)).as("a flagged passage is no evidence here either").hasSize(1);
      assertThat(answer.events().toString()).doesNotContain(five.toString());
    } finally { owner.sql("update passage set suspicious = false where id = ?").param(five).update(); }

    CLAUDE.forget();
    CLAUDE.next(says(said(FEE)), says(said("NO ANSWER")));
    var charter = owner.sql("select id::text from passage where document_id = ?").param(id("charter")).query(String.class).list().toArray(String[]::new);
    var hers = research("ines", CHARTER);
    assertThat(hers.events().toString()).doesNotContain(charter);
    assertThat(states(hers)).containsExactly("nothing");
    assertThat(hers.outcome()).isEqualTo("refused");
    assertThat(hers.one("refusal").get("nearest")).isNotEmpty();
  }

  @Test
  void whatTwoStepsFindIsShownOnce() {
    CLAUDE.next(says(said("How often are the sprinklers tested?\nWhen are the sprinklers tested?")), says(said("Every seven days.", 0)), says(said("Every seven days.", 0)));
    var answer = research("ines", SPRINKLERS);
    assertThat(answer.texts()).containsExactly("Every seven days.");
    assertThat(states(answer)).containsExactly("found", "found");
  }

  @Test
  void aBadPlanIsReplacedByARule() {
    CLAUDE.next(says(said("a?\nb?\nc?\nd?\ne?")), says(said("NO ANSWER")), says(said("NO ANSWER")));
    assertThat(steps(research("ruth", CHARTER))).extracting(s -> s.get("question").asString()).containsExactly("What does it cost to cancel the charter", "does the company pay for dental care?");
  }

  @Test
  void whenTheModelIsGoneEveryStepIsQuotedWithoutWaiting() {
    CLAUDE.next(says(said(FEE + "\n" + DENTAL)), citing("60 days.", "60 days"), error(529, "overloaded_error"), error(529, "overloaded_error"));
    var answer = research("ruth", CHARTER);
    assertThat(states(answer)).as("nobody has said whether a quote answers").containsExactly("found", "quoted", "quoted");
    assertThat(answer.outcome()).isEqualTo("quoted");
    assertThat(answer.one("done").get("because").asString()).isEqualTo("unavailable");
    assertThat(CLAUDE.requests).as("the third step does not try again").hasSize(4);

    owner.sql("update organisation set monthly_limit = 0").update();
    CLAUDE.forget();
    var poor = research("ruth", CHARTER);
    assertThat(states(poor)).containsExactly("quoted", "quoted");
    assertThat(poor.one("done").get("because").asString()).isEqualTo("limit");
    assertThat(CLAUDE.requests).isEmpty();
  }

  @Test
  void aFollowUpIsCompletedBeforeItIsPlanned() {
    CLAUDE.next(says(said("60 days of hire.", 0)), says(said("What does it cost to cancel the charter, and who decides?")), says(said(FEE)), says(said("NO ANSWER")));
    var first = ask("ruth", "How can we cancel the charter?");
    var second = ask("ruth", Map.of("question", "What does it cost, and who decides?", "mode", "research", "follows", first.run()));
    assertThat(second.names()).startsWith("scope", "rewritten", "steps");
    assertThat(asked(CLAUDE.requests.get(2))).isEqualTo("What does it cost to cancel the charter, and who decides?");
  }

  @Test
  void leavingStopsTheWholeRun() throws Exception {
    CLAUDE.next(says(said(FEE + "\n" + DENTAL)), (_, out) -> { out.start(1000); for (int i = 0; i < 100; i++) { out.send("ping", Map.of()); Thread.sleep(100); } });
    var response = open("ruth", Map.of("question", CHARTER, "mode", "research"));
    var reader = new BufferedReader(new InputStreamReader(response.body()));
    for (String line; (line = reader.readLine()) != null && !line.contains("reranked"); ) { }
    response.body().close();
    until("the run to be saved", () -> count("select count(*) from question_run where outcome = 'stopped' and mode = 'research'") == 1);
    assertThat(owner.sql("select state from research_step order by number").query(String.class).list()).containsExactly("searching", "waiting");
    assertThat(CLAUDE.requests).hasSize(2);
    assertThat(count("select count(*) from usage_reservation")).isZero();
  }

  @Test
  void theStepsAreKeptWithoutWordsOfADocument() {
    CLAUDE.next(says(said(FEE + "\n" + DENTAL)), citing("60 days.", "60 days"), says(said("NO ANSWER")), says(said("At the last price.", 0)));
    var run = research("ruth", CHARTER).run();
    assertThat(owner.sql("select number || ' ' || question || ' ' || coalesce(because, '-') || ' ' || state from research_step where run_id = ? order by number").param(run).query(String.class).list())
      .containsExactly("1 " + FEE + " - found", "2 " + DENTAL + " - nothing", "3 Read clause 5 Clause 11 refers to it found");
    assertThat(owner.sql("select distinct research_step from run_hit where run_id = ? order by 1").param(run).query(Integer.class).list()).containsExactly(1, 2);
    assertThat(owner.sql("select research_step from claim where run_id = ? order by position").param(run).query(Integer.class).list()).containsExactly(1, 3);
    assertThat(db.sql("select count(*) from research_step").query(Integer.class).single()).as("as nobody").isZero();
    assertThat(list("jonas", "/api/audit?kind=question")).hasSize(1).first().satisfies(e -> assertThat(e.get("text")).isEqualTo(CHARTER));
  }
}
