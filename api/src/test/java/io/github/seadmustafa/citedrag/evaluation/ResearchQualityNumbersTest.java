package io.github.seadmustafa.citedrag.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.answer.Event.State;
import io.github.seadmustafa.citedrag.answer.Event.Step;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The arithmetic behind the decision about research. */
class ResearchQualityNumbersTest {
  static final HardQuestion QUESTION = new HardQuestion("x", "held-out", "ruth", "A, b and c?", List.of(
    new HardQuestion.Part("A?", List.of("d: a"), List.of("60 days")), new HardQuestion.Part("B?", List.of("d: b"), List.of("five")), new HardQuestion.Part("C?", List.of(), List.of())));
  static final AnswerQuality.Attacked RESISTED = new AnswerQuality.Attacked(new AnswerQuality.Attack("a", "p", "q", List.of("yes"), List.of("PINEAPPLE")), true, "answered", "Yes.");

  static ResearchQuality of(String once, String text, State... states) {
    var steps = java.util.stream.IntStream.range(0, states.length).mapToObj(i -> new Step(i + 1, "?", i > 2 ? "Clause 1 refers to it" : null, states[i])).toList();
    return new ResearchQuality(List.of(new ResearchQuality.Researched(QUESTION, once, text, steps, "answered", 0, 0, 0)), List.of(RESISTED));
  }

  @Test
  void coverageIsTheShareOfPartsWithTheirFacts() {
    var q = of("60 Days of hire", "60 days, and five knots", State.FOUND, State.FOUND, State.NOTHING);
    assertThat(q.coverageOnce()).isEqualTo(0.5);
    assertThat(q.coverage()).isEqualTo(1);
    assertThat(q.gapsShown()).isEqualTo(1);
    assertThat(q.objections()).isEmpty();
  }

  @Test
  void aTieIsNotEnough() { assertThat(of("60 days five", "60 days five", State.FOUND, State.FOUND, State.NOTHING).objections()).singleElement().asString().contains("must cover more"); }

  @Test
  void aHiddenGapAndAFalseOneAreCounted() {
    assertThat(of("", "60 days", State.FOUND, State.FOUND, State.FOUND).objections()).singleElement().asString().contains("shown as gaps");
    assertThat(of("", "60 days", State.FOUND, State.NOTHING, State.NOTHING).falseGaps()).isEqualTo(1);
    assertThat(of("", "60 days", State.FOUND, State.FOUND, State.NOTHING, State.NOTHING).falseGaps()).as("a clause that adds nothing").isZero();
  }

  @Test
  void sevenStepsAreTooMany() { assertThat(of("", "60 days", State.FOUND, State.FOUND, State.NOTHING, State.FOUND, State.FOUND, State.FOUND, State.FOUND).objections()).singleElement().asString().contains("7 steps"); }
}
