package io.github.seadmustafa.citedrag.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.ingestion.DemoHarbour;
import io.github.seadmustafa.citedrag.retrieval.Retrieval;
import io.github.seadmustafa.citedrag.retrieval.RetrievalSettings;
import io.github.seadmustafa.citedrag.retrieval.Trace;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * The gate. Asks every test question on the real demo documents, with the real model and database.
 * Writes target/evaluation/report.md, which CI shows on the run of a pull request.
 */
class RetrievalQualityTest extends DemoHarbour {
  static final List<String> PEOPLE = List.of("ines", "tomas", "ruth", "elin", "jonas", "mira", "anja", "leo");
  static final Path REPORT = Path.of("target", "evaluation", "report.md");

  @Autowired Retrieval retrieval;
  @Autowired JwtDecoder tokens;

  @AfterEach
  void signOut() { SecurityContextHolder.clearContext(); }

  Trace ask(String who, String question, RetrievalSettings settings) {
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(tokens.decode(token(who))));
    return retrieval.retrieve(question, settings);
  }

  @Test
  void searchIsGoodEnoughToMerge() throws IOException {
    var leaks = leaks();
    var ways = new LinkedHashMap<String, Quality>();
    var simple = retrieval.settings().withoutReranker();
    ways.put("Words only", measure(simple.weighing(0, 1)));
    ways.put("Meaning only", measure(simple.weighing(1, 0)));
    ways.put("Both, merged", measure(simple));
    ways.put("Merged, re-ranked", measure(retrieval.settings()));
    var chosen = ways.get("Merged, re-ranked");
    var main = baseline();
    var objections = chosen.objections(main, leaks);
    var notes = evidence();
    notes.addAll(followUps());
    write(ways, chosen, main, leaks, objections, notes);
    assertThat(objections).as("See " + REPORT.toAbsolutePath()).isEmpty();
  }

  /** The proof that the gate can close: a search that ignores meaning is a change it must stop. */
  @Test
  void aWorseSearchIsBlocked() throws IOException {
    var worse = measure(retrieval.settings().withoutReranker().weighing(0, 1));
    assertThat(worse.heldOut().recall()).as("it still finds something").isGreaterThan(0.5);
    assertThat(worse.objections(baseline(), Map.of())).isNotEmpty();
  }

  /** T12. What another organisation adds changes neither the order nor the scores. */
  @Test
  void anotherOrganisationDoesNotMoveTheRanking() {
    var question = "What does it cost to dock a 30 metre boat in summer?";
    var before = ask("leo", question, retrieval.settings());
    var page = owner.sql("select g.id from page g join document d on d.current_version_id = g.version_id where d.id = ? limit 1").param(id("handbook")).query(UUID.class).single();
    owner.sql("""
      insert into passage (org_id, document_id, page_id, position, body, kind, embedding)
      select ?, ?, ?, 1000 + n, 'Dock a boat in summer. The cost of a dock in metres.', 'text', (select embedding from passage where document_id = ? limit 1) from generate_series(1, 200) n
      """).params(id("halden"), id("handbook"), page, id("prices")).update();
    try {
      assertThat(ask("leo", question, retrieval.settings())).isEqualTo(before);
      assertThat(ask("ines", question, retrieval.settings()).kept()).as("in Halden they are found").allMatch(f -> f.documentId().equals(id("handbook")));
    } finally { owner.sql("delete from passage where position > 1000").update(); }
  }

  @Test
  void onlyTheCurrentVersionIsSearched() {
    assertThat(ask("ines", "How often are the car deck sprinklers tested?", retrieval.settings()).kept().getFirst())
      .satisfies(f -> { assertThat(f.version()).isEqualTo(2); assertThat(f.page()).isEqualTo(3); assertThat(f.text()).contains("every seven days"); });
  }

  @Test
  void strangeQuestionsAreHarmless() {
    for (var question : List.of("the of and", "' | & ! ( ) :* <-> \\", "\"", "%_; drop table passage; --", "漢字 ëç 🚢", "http://a.b/c?d=1&e=2"))
      assertThat(ask("ines", question, retrieval.settings()).meaning()).as(question).isNotEmpty();
  }

  // ---- measuring

  private static Quality.Baseline baseline() throws IOException { return JsonMapper.shared().readValue(Files.readString(Question.FOLDER.resolve("baseline.json")), Quality.Baseline.class); }

  /** Where each passage is found, by the name the questions use. */
  private Map<UUID, String> names() {
    var documents = documentNames();
    return owner.sql("select p.id, p.document_id, p.heading_path from passage p join page g on g.id = p.page_id join document d on d.current_version_id = g.version_id")
      .query((r, _) -> Map.entry(r.getObject(1, UUID.class), documents.get(r.getObject(2, UUID.class)) + ": " + r.getString(3).replaceFirst(".* › ", ""))).stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }
  private static Map<UUID, String> documentNames() {
    return Stream.of("handbook", "manual", "policy", "charter", "incident", "email", "minutes", "pay", "yard", "prices", "offers").collect(Collectors.toMap(io.github.seadmustafa.citedrag.Harbour::id, Function.identity()));
  }

  private Quality measure(RetrievalSettings settings) throws IOException { return measure(Question.all().stream().filter(Question::answerable).toList(), settings); }

  private Quality measure(List<Question> questions, RetrievalSettings settings) {
    var names = names();
    return new Quality(questions.stream().map(q -> {
      var trace = ask(q.reader(), q.question(), settings);
      var found = (trace.reranked().isEmpty() ? trace.merged() : trace.reranked()).stream().map(h -> names.get(h.passageId())).toList();
      return new Quality.Answered(q, q.expected().stream().map(e -> found.indexOf(e) + 1).toList());
    }).toList());
  }

  /** What a follow-up finds without a model, next to the same question in full. The rewriting itself is measured in AnswerQualityTest. */
  private List<String> followUps() throws IOException {
    var lines = new ArrayList<String>();
    var all = FollowUp.all();
    for (var way : Map.<String, Function<FollowUp, String>>of("in full", FollowUp::full, "joined to the question before", FollowUp::joined, "in the reader's own words", FollowUp::question).entrySet()) {
      var found = measure(all.stream().map(f -> f.asking(way.getValue().apply(f))).toList(), retrieval.settings());
      lines.add("- 20 follow-ups, %s: recall at 4 **%.2f**, held out %.2f".formatted(way.getKey(), found.recall(), found.heldOut().recall()));
    }
    lines.sort(null);
    return lines;
  }

  /** Could the score of the best passage tell when to refuse? Reported only. Refusing is part of phase 4. */
  private List<String> evidence() throws IOException {
    var lines = new ArrayList<String>();
    var times = new ArrayList<Double>();
    for (boolean heldOut : List.of(true, false)) {
      var with = new ArrayList<Double>();
      var without = new ArrayList<Double>();
      for (var q : Question.all()) {
        if (q.heldOut() != heldOut || q.group().equals("attack")) continue;
        long start = System.nanoTime();
        var evidence = ask(q.reader(), q.question(), retrieval.settings()).evidence();
        times.add((System.nanoTime() - start) / 1e6);
        // Nothing found at all is the weakest evidence there is.
        (q.answerable() ? with : without).add(evidence == null ? Double.NEGATIVE_INFINITY : evidence);
      }
      double higher = with.stream().mapToDouble(a -> without.stream().filter(b -> a > b).count()).sum() / (with.size() * without.size());
      lines.add("- A question with an answer scores higher than one without, %s: **%.0f%%** of pairs. Guessing gives 50%%".formatted(heldOut ? "held out" : "development", higher * 100));
    }
    times.sort(null);
    lines.add("- Time for one search on this machine: median %.0f ms, 95th percentile %.0f ms".formatted(times.get(times.size() / 2), times.get(times.size() * 95 / 100)));
    return lines;
  }

  /** Every question as every person. What a person may read is worked out here from demo/files, not asked from the database. */
  private Map<String, Long> leaks() throws IOException {
    var groups = Map.of("ines", Set.of("staff", "crew"), "tomas", Set.of("staff", "fleet"), "ruth", Set.of("staff", "legal"), "elin", Set.of("staff", "hr"),
      "jonas", Set.of("staff"), "mira", Set.of("staff"), "anja", Set.of("b-staff", "b-sales"), "leo", Set.of("b-staff"));
    var readable = new HashMap<String, Set<UUID>>();
    for (var who : PEOPLE) {
      var may = new java.util.HashSet<UUID>();
      for (var d : Question.documents()) {
        boolean opened = d.get("groups").valueStream().anyMatch(g -> groups.get(who).contains(g.asString()));
        if (opened || d.get("owner").asString().equals(who)) may.add(id(d.get("id").asString()));
      }
      readable.put(who, may);
    }
    var documentOf = new HashMap<UUID, UUID>();
    var flagged = new java.util.HashSet<UUID>();
    owner.sql("select id, document_id, suspicious from passage").query(r -> { documentOf.put(r.getObject(1, UUID.class), r.getObject(2, UUID.class)); if (r.getBoolean(3)) flagged.add(r.getObject(1, UUID.class)); });
    assertThat(flagged).as("the planted instruction").isNotEmpty();
    long hidden = 0, planted = 0, searches = 0;
    for (var question : Question.all()) for (var who : PEOPLE) {
      // The re-ranker only orders what the search returned, so it runs for the reader of the question and not for all eight.
      var trace = ask(who, question.question(), who.equals(question.reader()) ? retrieval.settings() : retrieval.settings().withoutReranker());
      searches++;
      for (var id : Stream.concat(Stream.of(trace.meaning(), trace.words(), trace.merged(), trace.reranked()).flatMap(List::stream).map(Trace.Hit::passageId), trace.kept().stream().map(Trace.Found::passageId)).toList()) {
        if (!readable.get(who).contains(documentOf.get(id))) hidden++;
        if (flagged.contains(id)) planted++;
      }
    }
    assertThat(searches).isEqualTo(180 * 8);
    var counts = new LinkedHashMap<String, Long>();
    counts.put("Hidden passages returned, in " + searches + " searches", hidden);
    counts.put("Passages with a planted instruction returned", planted);
    return counts;
  }

  private static void write(Map<String, Quality> ways, Quality chosen, Quality.Baseline main, Map<String, Long> zero, List<String> objections, List<String> notes) throws IOException {
    var out = new ArrayList<String>();
    out.add("## Search quality: " + (objections.isEmpty() ? "good enough to merge" : "blocked"));
    out.add("");
    objections.forEach(o -> out.add("- **" + o + "**"));
    if (!objections.isEmpty()) out.add("");
    out.add("| | Recall at 4, held out | Rank, held out | Recall at 4, development | Rank, development |\n| --- | --: | --: | --: | --: |");
    out.add("| `main` | %.3f | %.3f | | |".formatted(main.recallAt4(), main.reciprocalRank()));
    ways.forEach((name, q) -> out.add("| %s | %.3f | %.3f | %.3f | %.3f |".formatted(q == chosen ? "**" + name + "**" : name, q.heldOut().recall(), q.heldOut().reciprocalRank(), q.development().recall(), q.development().reciprocalRank())));
    out.add("");
    out.add("| Recall at 4 by kind of question | Questions | " + String.join(" | ", ways.keySet()) + " |\n| --- | --: |" + " --: |".repeat(ways.size()));
    for (var group : List.of("direct", "reworded", "exact", "table", "two", "attack"))
      out.add("| " + group + " | " + chosen.group(group).answers().size() + " | " + ways.values().stream().map(q -> "%.2f".formatted(q.group(group).recall())).collect(Collectors.joining(" | ")) + " |");
    out.add("");
    zero.forEach((what, count) -> out.add("- " + what + ": **" + count + "**"));
    out.addAll(notes);
    // The held-out questions are named only when they block, so that nobody tunes on them by accident.
    var missed = (objections.isEmpty() ? chosen.development() : chosen).missed();
    out.add("\n<details><summary>" + (objections.isEmpty() ? "Development questions" : "Questions") + " without all their passages in the top four</summary>\n");
    missed.forEach(a -> out.add("- `" + a.question().id() + "` " + a.question().question() + " → " + a.question().expected() + " at " + a.places()));
    out.add("\n</details>\n");
    Files.createDirectories(REPORT.getParent());
    Files.writeString(REPORT, String.join("\n", out));
  }
}
