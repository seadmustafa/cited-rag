package io.github.seadmustafa.citedrag.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.ingestion.Comparison.Change;
import io.github.seadmustafa.citedrag.ingestion.Comparison.Kind;
import io.github.seadmustafa.citedrag.ingestion.Comparison.Passage;
import io.github.seadmustafa.citedrag.ingestion.Comparison.Words;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ComparisonTest {
  private static Passage p(String heading, String text) { return new Passage(heading, text); }

  @Test
  void aChangedWordIsTheOnlyOneMarked() {
    var changes = Comparison.of(List.of(p("Deck › Sprinklers", "Test them every fourteen days, one zone at a time.")), List.of(p("Deck › Sprinklers", "Test them every seven days, one zone at a time.")));
    assertThat(changes).containsExactly(new Change(Kind.CHANGED, "Sprinklers",
      List.of(new Words("Test them every", false), new Words("fourteen", true), new Words("days, one zone at a time.", false)),
      List.of(new Words("Test them every", false), new Words("seven", true), new Words("days, one zone at a time.", false))));
  }

  @Test
  void aRemovedPassageStandsWhereItWas() {
    var changes = Comparison.of(List.of(p("A", "one"), p("B", "two"), p("C", "three")), List.of(p("A", "one"), p("C", "three"), p("D", "something else")));
    assertThat(changes).extracting(c -> c.kind() + " " + c.heading()).containsExactly("SAME A", "REMOVED B", "SAME C", "ADDED D");
    assertThat(changes.get(1).after()).isNull();
    assertThat(changes.get(3).before()).isNull();
  }

  @Test
  void aNewHeadingDoesNotHideAPassage() {
    var changes = Comparison.of(List.of(p("Bow door", "All four locks must show green before the ramp moves.")), List.of(p("Inner ramp", "All four locks must show green before the ramp moves.")));
    assertThat(changes).singleElement().returns(Kind.CHANGED, Change::kind);
  }

  @Test
  void passagesWithTheSameHeadingKeepTheirOrder() {
    var changes = Comparison.of(List.of(p("Rules", "first part"), p("Rules", "second part")), List.of(p("Rules", "first part, longer"), p("Rules", "second part")));
    assertThat(changes).extracting(Change::kind).containsExactly(Kind.CHANGED, Kind.SAME);
    assertThat(Comparison.of(List.of(), List.of(p("", "new")))).extracting(Change::kind).containsExactly(Kind.ADDED);
  }

  @Test
  void aLargeDocumentWithNothingInCommonIsNoTrap() {
    var old = IntStream.range(0, 3000).mapToObj(i -> p("Old " + i, "alpha beta " + i)).toList();
    var now = IntStream.range(0, 3000).mapToObj(i -> p("New " + i, "gamma delta x" + i)).toList();
    org.junit.jupiter.api.Assertions.assertTimeout(Duration.ofSeconds(5), () -> assertThat(Comparison.of(old, now)).hasSize(6000));
  }
}
