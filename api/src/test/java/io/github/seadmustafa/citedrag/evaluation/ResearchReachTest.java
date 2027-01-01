package io.github.seadmustafa.citedrag.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.Harbour;
import io.github.seadmustafa.citedrag.ingestion.DemoHarbour;
import io.github.seadmustafa.citedrag.research.Research;
import io.github.seadmustafa.citedrag.retrieval.Retrieval;
import io.github.seadmustafa.citedrag.retrieval.RetrievalSettings;
import io.github.seadmustafa.citedrag.retrieval.Trace;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Could several searches find more than one? This part of the comparison needs no model: for each thing a hard question asks,
 * are the passages that answer it among those the model would read? What the model makes of them is measured in AnswerQualityTest.
 */
class ResearchReachTest extends DemoHarbour {
  static final Path REPORT = Path.of("target", "evaluation", "research.md");

  @Autowired Retrieval retrieval;
  @Autowired JwtDecoder tokens;

  @AfterEach
  void signOut() { SecurityContextHolder.clearContext(); }

  /** @param reached the share of the things asked for whose passages are all there, and how many passages are read for a question */
  record Reach(double reached, double read) {}

  @Test
  void severalSearchesReachAtLeastAsMuchAsOne() throws IOException {
    var names = names();
    var usual = retrieval.settings();
    var ways = new LinkedHashMap<String, Function<HardQuestion, Set<String>>>();
    ways.put("One search", q -> kept(q.reader(), List.of(q.question()), usual, names));
    ways.put("One search that keeps 12 passages", q -> kept(q.reader(), List.of(q.question()), keeping(usual, 12), names));
    ways.put("One search that keeps 18 passages", q -> kept(q.reader(), List.of(q.question()), keeping(usual, 18), names));
    ways.put("Divided by rule", q -> kept(q.reader(), Research.withoutModel(q.question()), usual, names));
    ways.put("Divided by hand", q -> kept(q.reader(), q.parts().stream().map(HardQuestion.Part::question).toList(), usual, names));

    var questions = HardQuestion.all();
    var out = new ArrayList<>(List.of("## Research: what several searches reach", "",
      "%d questions ask for %d things. %d of them have an answer for this reader.".formatted(questions.size(), questions.stream().mapToInt(q -> q.parts().size()).sum(), questions.stream().mapToInt(q -> q.answerable().size()).sum()), "",
      "| | Reached, held out | Reached, development | Passages read for a question |", "| --- | --: | --: | --: |"));
    var all = new HashMap<String, Reach>();
    var missed = new ArrayList<String>();
    ways.forEach((name, way) -> {
      var held = reach(questions.stream().filter(HardQuestion::heldOut).toList(), way, null);
      var development = reach(questions.stream().filter(q -> !q.heldOut()).toList(), way, missed);
      all.put(name, reach(questions, way, null));
      out.add("| %s | %.3f | %.3f | %.1f |".formatted(name, held.reached(), development.reached(), all.get(name).read()));
      if (!missed.isEmpty()) missed.add("");
    });
    out.add("\n<details><summary>Development questions, not reached</summary>\n");
    out.addAll(missed);
    out.add("\n</details>\n");
    Files.createDirectories(REPORT.getParent());
    Files.write(REPORT, out);

    assertThat(all.get("Divided by hand").reached()).as("See " + REPORT.toAbsolutePath()).isGreaterThanOrEqualTo(all.get("One search").reached()).isGreaterThanOrEqualTo(0.9);
  }

  /** So that a gap in the test data is not mistaken for a gap in the documents. */
  @Test
  void everyExpectedPassageExistsAndItsReaderMayOpenIt() throws IOException {
    var names = names();
    for (var q : HardQuestion.all()) for (var part : q.parts()) for (var expected : part.expected()) {
      assertThat(names).as(q.id()).containsValue(expected);
      var trace = ask(q.reader(), part.question(), keeping(retrieval.settings(), 100));
      assertThat(trace.merged()).as(q.id() + ", " + expected).extracting(h -> names.get(h.passageId())).contains(expected);
    }
  }

  private static RetrievalSettings keeping(RetrievalSettings s, int keep) { return new RetrievalSettings(s.candidates(), Math.max(s.rerank(), keep), keep, s.meaningWeight(), s.wordsWeight(), s.fusion()); }

  private static Reach reach(List<HardQuestion> questions, Function<HardQuestion, Set<String>> way, List<String> missed) {
    int reached = 0, parts = 0, read = 0;
    for (var q : questions) {
      var found = way.apply(q);
      read += found.size();
      for (var part : q.answerable()) {
        parts++;
        if (found.containsAll(part.expected())) reached++;
        else if (missed != null) missed.add("- `" + q.id() + "` " + part.question());
      }
    }
    return new Reach(reached / (double) parts, read / (double) questions.size());
  }

  private Set<String> kept(String who, List<String> searches, RetrievalSettings settings, Map<UUID, String> names) {
    var kept = new LinkedHashSet<String>();
    for (var search : searches) ask(who, search, settings).kept().forEach(f -> kept.add(names.get(f.passageId())));
    return kept;
  }

  private Trace ask(String who, String question, RetrievalSettings settings) {
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(tokens.decode(token(who))));
    return retrieval.retrieve(question, settings);
  }

  private static Map<UUID, String> names() {
    var documents = new HashMap<UUID, String>();
    for (var name : List.of("handbook", "manual", "policy", "charter", "incident", "email", "minutes", "pay", "yard", "prices", "offers")) documents.put(Harbour.id(name), name);
    var names = new HashMap<UUID, String>();
    owner.sql("select p.id, p.document_id, p.heading_path from passage p join page g on g.id = p.page_id join document d on d.current_version_id = g.version_id")
      .query(r -> { names.put(r.getObject(1, UUID.class), documents.get(r.getObject(2, UUID.class)) + ": " + r.getString(3).replaceFirst(".* › ", "")); });
    return names;
  }
}
