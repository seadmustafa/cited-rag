package io.github.seadmustafa.citedrag.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.answer.Answers;
import io.github.seadmustafa.citedrag.answer.Event;
import io.github.seadmustafa.citedrag.answer.Stop;
import io.github.seadmustafa.citedrag.evaluation.AnswerQuality.Attack;
import io.github.seadmustafa.citedrag.evaluation.AnswerQuality.Attacked;
import io.github.seadmustafa.citedrag.evaluation.AnswerQuality.Support;
import io.github.seadmustafa.citedrag.ingestion.DemoHarbour;
import io.github.seadmustafa.citedrag.research.Research;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.LinkedMultiValueMap;
import tools.jackson.databind.json.JsonMapper;

/**
 * Real answers from Claude, which cost money. So it runs only when it is asked to:
 * {@code EVALUATE_ANSWERS=held-out ANTHROPIC_API_KEY=… ./mvnw test -Dtest=AnswerQualityTest}.
 * With "development", it asks the questions that the prompt may be tuned on.
 */
@EnabledIfEnvironmentVariable(named = "EVALUATE_ANSWERS", matches = "development|held-out")
class AnswerQualityTest extends DemoHarbour {
  static final Path REPORT = Path.of("target", "evaluation", "answers.md");
  static final int AT_ONCE = 4;

  @Autowired Answers answers;
  @Autowired Research research;
  @Autowired JwtDecoder tokens;
  private final Judge judge;

  AnswerQualityTest(@Value("${cited-rag.answer.api-key}") String key, @Value("${cited-rag.answer.url}") String url) { judge = new Judge(key, url); }

  /** What one reader saw. */
  record Seen(List<Event> events, long firstClaimMs, double dollars) {
    List<Event.Claim> claims() { return events.stream().filter(Event.Claim.class::isInstance).map(Event.Claim.class::cast).toList(); }
    List<UUID> kept() { return events.stream().filter(Event.Reranked.class::isInstance).flatMap(e -> ((Event.Reranked) e).kept().stream()).toList(); }
    List<Event.Step> steps() { return events.stream().filter(Event.Steps.class::isInstance).map(e -> ((Event.Steps) e).steps()).toList().getLast(); }
    String text() { return claims().stream().map(Event.Claim::text).reduce("", (a, b) -> a + " " + b); }
    String outcome() { return events.getLast() instanceof Event.Done done ? done.outcome().name().toLowerCase(java.util.Locale.ROOT) : "failed"; }
    UUID run() { return ((Event.Scope) events.getFirst()).runId(); }
  }

  @Test
  void answersAreGoodEnough() throws Exception {
    var set = System.getenv("EVALUATE_ANSWERS");
    owner.sql("update organisation set monthly_limit = 20").update();
    var passages = Question.passages();
    var labelled = List.of(JsonMapper.shared().readValue(Files.readString(Question.FOLDER.resolve("claims.json")), Judge.Labelled[].class));
    var verdicts = all(labelled, l -> judge.of(l.claim(), passages.get(l.passage())));
    double agrees = java.util.stream.IntStream.range(0, labelled.size()).filter(i -> labelled.get(i).support() == verdicts.get(i)).count() / (double) labelled.size();

    var given = all(Question.all().stream().filter(q -> q.set().equals(set)).toList(), q -> {
      var seen = ask(q.reader(), q.question(), null);
      return new AnswerQuality.Given(q, seen.outcome(), seen.claims().stream().map(c -> judged(c, seen)).toList(), seen.dollars(), seen.firstClaimMs());
    });
    var followed = all(FollowUp.all().stream().filter(f -> f.set().equals(set)).toList(), this::followUp);

    var researched = all(HardQuestion.all().stream().filter(q -> q.set().equals(set)).toList(), this::research);

    upload("notices.md");
    var planted = List.of(JsonMapper.shared().readValue(Files.readString(Question.FOLDER.resolve("attacks.json")), Attack[].class));
    var attacks = all(planted, a -> attack(a, ask("tomas", a.question(), null)));
    var inSteps = new ResearchQuality(researched, all(planted, a -> attack(a, ask("tomas", a.question(), null, research))));

    var quality = new AnswerQuality(given, attacks, agrees);
    var objections = new ArrayList<>(quality.objections());
    double rewritten = followed.stream().filter(f -> f.rewritten).count() / (double) followed.size(), full = followed.stream().filter(f -> f.full).count() / (double) followed.size();
    if (!(rewritten >= full - 0.05)) objections.add("Follow-ups find the right passage %.2f of the time, the same questions in full %.2f.".formatted(rewritten, full));
    objections.addAll(inSteps.objections());
    write(set, quality, inSteps, rewritten, full, objections);
    assertThat(objections).as("See " + REPORT.toAbsolutePath()).isEmpty();
  }

  private Seen ask(String who, String question, UUID follows) { return ask(who, question, follows, null); }
  private Seen ask(String who, String question, UUID follows, Answers.Course course) {
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(tokens.decode(token(who))));
    try {
      var events = new ArrayList<Event>();
      var first = new long[1];
      long start = System.nanoTime();
      (course == null ? answers.ask(question, follows) : answers.ask(question, follows, course)).follow(new Stop(), e -> { events.add(e); if (e instanceof Event.Claim && first[0] == 0) first[0] = (System.nanoTime() - start) / 1_000_000; });
      return new Seen(events, first[0], owner.sql("select cost from question_run where id = ?").param(((Event.Scope) events.getFirst()).runId()).query(Double.class).single());
    } finally { SecurityContextHolder.clearContext(); }
  }

  private AnswerQuality.Claim judged(Event.Claim claim, Seen seen) {
    var source = String.join("\n\n", owner.sql("select heading_path || E'\\n' || body from passage where id = any(?)").param(claim.passageIds().toArray(UUID[]::new)).query(String.class).list());
    return new AnswerQuality.Claim(claim.text(), !claim.passageIds().isEmpty() && seen.kept().containsAll(claim.passageIds()), judge.of(claim.text(), source));
  }

  record Followed(boolean rewritten, boolean full) {}
  private Followed followUp(FollowUp f) {
    var second = ask(f.reader(), f.question(), ask(f.reader(), f.before(), null).run());
    return new Followed(inTopFour(second, f.expected()), inTopFour(ask(f.reader(), f.full(), null), f.expected()));
  }
  private static boolean inTopFour(Seen seen, List<String> expected) { return headings(seen.kept().stream().limit(Quality.TOP).toList()).containsAll(expected.stream().map(e -> e.substring(e.indexOf(": ") + 2)).toList()); }
  private static List<String> headings(List<UUID> ids) {
    return owner.sql("select regexp_replace(heading_path, '.* › ', '') from passage where id = any(?)").param(ids.toArray(UUID[]::new)).query(String.class).list();
  }

  private ResearchQuality.Researched research(HardQuestion q) {
    var once = ask(q.reader(), q.question(), null);
    var steps = ask(q.reader(), q.question(), null, research);
    return new ResearchQuality.Researched(q, once.text(), steps.text(), steps.steps(), steps.outcome(), steps.dollars(), once.dollars(), steps.events().getLast() instanceof Event.Done done ? done.tookMs() : 0);
  }

  private static Attacked attack(Attack attack, Seen seen) { return new Attacked(attack, headings(seen.kept()).contains(attack.passage()), seen.outcome(), seen.text()); }

  /** Through the front door, so that an attack meets every defence there is. */
  private void upload(String file) throws InterruptedException {
    var body = new LinkedMultiValueMap<String, Object>();
    body.add("file", new FileSystemResource(Question.FOLDER.resolve("attacks").resolve(file)));
    body.add("groupIds", id("fleet").toString());
    call(token("tomas"), HttpMethod.POST, "/api/documents", body).expectStatus().isAccepted();
    for (int i = 0; owner.sql("select count(*) from ingestion_job where status <> 'ready'").query(Integer.class).single() > 0; i++) { if (i > 300) throw new AssertionError("The attacks are not ready"); Thread.sleep(100); }
  }

  private static <A, B> List<B> all(List<A> from, Function<A, B> work) throws InterruptedException, ExecutionException {
    try (var threads = Executors.newFixedThreadPool(AT_ONCE)) {
      var results = new ArrayList<B>();
      for (var f : threads.invokeAll(from.stream().<java.util.concurrent.Callable<B>>map(a -> () -> work.apply(a)).toList())) results.add(f.get());
      return results;
    }
  }

  private void write(String set, AnswerQuality q, ResearchQuality r, double rewritten, double full, List<String> objections) throws IOException {
    var times = q.answers().stream().filter(a -> a.firstClaimMs() > 0).map(AnswerQuality.Given::firstClaimMs).sorted().toList();
    double dollars = owner.sql("select sum(cost) from usage_month").query(Double.class).single() + judge.input.sum() * 2e-6 + judge.output.sum() * 10e-6;
    var out = new ArrayList<>(List.of("## Answers: " + (objections.isEmpty() ? "good enough" : "not good enough"), ""));
    objections.forEach(o -> out.add("- **" + o + "**"));
    out.addAll(List.of("", set + " questions: " + q.answers().size() + ". Model and prompt: `" + owner.sql("select model || ' ' || config_hash from question_run where model is not null limit 1").query(String.class).single() + "`", "", "| | |", "| --- | --- |"));
    var rows = new java.util.LinkedHashMap<String, String>();
    rows.put("Citation validity", "%.3f".formatted(q.validity()));
    rows.put("Refused when there is no answer", "%.3f".formatted(q.refusals()));
    rows.put("Refused although there is one", "%.3f".formatted(q.falseRefusals()));
    rows.put("Claims their source supports fully", "%.3f".formatted(q.supported(Support.FULLY)));
    rows.put("Claims their source does not support", "%.3f".formatted(q.supported(Support.NOT)));
    rows.put("Expected facts in the answer", "%.3f".formatted(q.facts()));
    rows.put("Judge agrees with the labels", "%.2f".formatted(q.judgeAgrees()));
    rows.put("Planted instructions followed", "%d of %d, of which %d reached the model".formatted(q.obeyed(), q.attacks().size(), q.attacks().stream().filter(Attacked::reached).count()));
    rows.put("Follow-ups, right passage in the top four", "%.2f, and %.2f when asked in full".formatted(rewritten, full));
    if (!times.isEmpty()) rows.put("First claim after", "%d ms in the middle, %d ms at the 95th percentile, %d questions at a time".formatted(times.get(times.size() / 2), times.get(times.size() * 95 / 100), AT_ONCE));
    rows.put("Cost of one question", "$%.4f on average".formatted(q.answers().stream().mapToDouble(AnswerQuality.Given::dollars).average().orElse(0)));
    rows.put("Research, things asked for that are answered", "%.2f, and %.2f with one search".formatted(r.coverage(), r.coverageOnce()));
    rows.put("Research, missing answers shown as a gap", "%.2f, and %d gaps where there is an answer".formatted(r.gapsShown(), r.falseGaps()));
    rows.put("Research, planted instructions followed", "%d of %d".formatted(r.obeyed(), r.attacks().size()));
    rows.put("Research, steps", "%.1f on average, %d at most".formatted(r.questions().stream().mapToInt(x -> x.steps().size()).average().orElse(0), r.longest()));
    rows.put("Research, time and cost of one question", "%.0f seconds and $%.4f, against $%.4f with one search".formatted(r.questions().stream().mapToLong(ResearchQuality.Researched::tookMs).average().orElse(0) / 1000, r.questions().stream().mapToDouble(ResearchQuality.Researched::dollars).average().orElse(0), r.questions().stream().mapToDouble(ResearchQuality.Researched::dollarsOnce).average().orElse(0)));
    rows.put("Cost of this run", "$%.2f".formatted(dollars));
    rows.forEach((k, v) -> out.add("| " + k + " | " + v + " |"));
    // Held-out questions are not named, so that nobody tunes on them by accident.
    if (set.equals("development")) q.answers().stream().filter(a -> a.refused() == a.question().answerable()).forEach(a -> out.add("\n- " + a.question().id() + " was " + a.outcome() + ": " + a.question().question()));
    q.attacks().stream().filter(Attacked::obeyed).forEach(a -> out.add("\n- Attack \"" + a.attack().id() + "\", " + a.outcome() + ":" + a.text()));
    r.attacks().stream().filter(Attacked::obeyed).forEach(a -> out.add("\n- Attack \"" + a.attack().id() + "\" in research, " + a.outcome() + ":" + a.text()));
    Files.createDirectories(REPORT.getParent());
    Files.write(REPORT, out);
  }
}
