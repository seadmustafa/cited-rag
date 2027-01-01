package io.github.seadmustafa.citedrag.research;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlanTest {
  @Test
  void aPlanIsOneQuestionOnEachLine() {
    assertThat(Plan.read("What is the fee?\nWho pays for fuel?")).contains(List.of("What is the fee?", "Who pays for fuel?"));
    assertThat(Plan.read("\n1. What is the fee?\n\n 2) Who pays?\n- What is the fee?\n")).as("numbers, empty lines and repetition").contains(List.of("What is the fee?", "Who pays?"));
    assertThat(Plan.read("14 hours of work: is that allowed?")).contains(List.of("14 hours of work: is that allowed?"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " \n ", "1\n2", "a?\nb?\nc?\nd?\ne?"})
  void anythingElseIsNotAPlan(String reply) { assertThat(Plan.read(reply)).isEmpty(); }

  @Test
  void aQuestionThatIsTooLongIsNotAPlan() { assertThat(Plan.read("x".repeat(301))).isEmpty(); }

  @Test
  void withoutAModelItIsCutWhereItJoinsTwoThings() {
    assertThat(Plan.split("Can we cancel the charter, and does the board want to?")).containsExactly("Can we cancel the charter", "does the board want to?");
    assertThat(Plan.split("How often are the sprinklers tested?")).containsExactly("How often are the sprinklers tested?");
    assertThat(Plan.split("What about snacks and meals?")).as("two words are not a question").containsExactly("What about snacks and meals?");
    assertThat(Plan.split("What is a one, what is a two, what is a three, what is a four, what is a five?")).as("the rest stays in the last one").hasSize(4).last().isEqualTo("what is a four, what is a five?");
  }

  @Test
  void aReferenceIsFoundByItsNumber() {
    assertThat(References.in("bought back by the Owner under clause 5.")).extracting(Object::toString).containsExactly("clause 5");
    assertThat(References.in("See Sections 4.3 and 4.4, Article 7, clause 5 and clause 5.")).extracting(Object::toString).containsExactly("section 4.3", "section 4.4", "article 7", "clause 5");
    assertThat(References.in("Under clause 5, 90 days' notice is due in 2026.")).extracting(Object::toString).contains("clause 5").doesNotContain("clause 2026");
    assertThat(References.in("This clause has 5 parts. The subsection 3 is not ours.")).isEmpty();
  }

  @Test
  void theReasonHoldsNumbersAndNoText() {
    var to = new References.Reference("clause", "5");
    assertThat(References.because(to, "Ending it › 11. Cancellation by the Charterer")).isEqualTo("Clause 11 refers to it");
    assertThat(References.because(to, "Cancellation")).isEqualTo("A passage found before refers to it");
  }
}
