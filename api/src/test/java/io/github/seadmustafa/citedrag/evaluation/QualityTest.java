package io.github.seadmustafa.citedrag.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The measuring itself, and the questions it uses. */
class QualityTest {
  static Quality.Answered answer(String set, Integer... places) { return new Quality.Answered(new Question("x", set, "direct", "ines", "?", List.of(), List.of()), List.of(places)); }
  static Quality found(int right, int of) { return new Quality(IntStream.range(0, of).mapToObj(i -> answer("held-out", i < right ? 1 : 0)).toList()); }
  static final Map<String, Long> CLEAN = Map.of("Leaks", 0L);

  @Test
  void theNumbersAreRight() {
    var quality = new Quality(List.of(answer("held-out", 1), answer("held-out", 2, 5), answer("held-out", 0)));
    assertThat(quality.recall()).isCloseTo(0.5, within(1e-9));
    assertThat(quality.reciprocalRank()).isCloseTo(0.5, within(1e-9));
    assertThat(quality.missed()).hasSize(2);
  }

  @Test
  void theGateOpensOnlyForGoodWork() {
    assertThat(found(95, 100).objections(new Quality.Baseline(0.96, 1), CLEAN)).isEmpty();
    assertThat(found(89, 100).objections(new Quality.Baseline(0.89, 1), CLEAN)).singleElement().asString().contains("at least 0.90");
    assertThat(found(92, 100).objections(new Quality.Baseline(0.96, 1), CLEAN)).singleElement().asString().contains("On main");
    assertThat(found(95, 100).objections(new Quality.Baseline(0.96, 1), Map.of("Leaks", 1L))).containsExactly("Leaks: 1. It must be 0.");
    assertThat(new Quality(List.of()).objections(new Quality.Baseline(0, 0), CLEAN)).as("no questions is not a success").isNotEmpty();
  }

  @Test
  void developmentQuestionsDoNotCount() {
    var quality = new Quality(List.of(answer("held-out", 0), answer("development", 1), answer("development", 1)));
    assertThat(quality.objections(new Quality.Baseline(0, 0), CLEAN)).isNotEmpty();
  }

  @Test
  void everyQuestionPointsToAPassageThatHoldsItsFacts() throws Exception {
    var passages = Question.passages();
    var questions = Question.all();
    assertThat(questions).hasSize(180).extracting(Question::id).doesNotHaveDuplicates();
    assertThat(questions.stream().filter(Question::heldOut)).hasSize(72);
    assertThat(questions).allSatisfy(q -> {
      assertThat(passages.keySet()).containsAll(q.expected());
      assertThat(q.facts()).allMatch(f -> q.expected().stream().anyMatch(e -> passages.get(e).contains(f)));
    });
  }
}
