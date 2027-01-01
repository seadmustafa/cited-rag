package io.github.seadmustafa.citedrag.evaluation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The numbers of docs/08-evaluation.md for one way to search. */
record Quality(List<Answered> answers) {
  static final int TOP = 4;
  static final double ENOUGH = 0.90, MAY_FALL = 0.03;

  /** @param places where each right passage was found, counted from 1. 0 means nowhere */
  record Answered(Question question, List<Integer> places) {
    /** The share of the right passages in the top four. A question with two sources can score a half. */
    double recall() { return places.stream().filter(p -> p > 0 && p <= TOP).count() / (double) places.size(); }
    double reciprocalRank() { return places.stream().filter(p -> p > 0).mapToDouble(p -> 1.0 / p).max().orElse(0); }
  }
  /** @param below what this branch is compared with */
  record Baseline(double recallAt4, double reciprocalRank) {}

  Quality heldOut() { return new Quality(answers.stream().filter(a -> a.question().heldOut()).toList()); }
  Quality development() { return new Quality(answers.stream().filter(a -> !a.question().heldOut()).toList()); }
  Quality group(String group) { return new Quality(answers.stream().filter(a -> a.question().group().equals(group)).toList()); }

  double recall() { return answers.stream().mapToDouble(Answered::recall).average().orElse(Double.NaN); }
  double reciprocalRank() { return answers.stream().mapToDouble(Answered::reciprocalRank).average().orElse(Double.NaN); }
  List<Answered> missed() { return answers.stream().filter(a -> a.recall() < 1).toList(); }

  /** Why this may not be merged. Empty when it may. Only the held-out questions decide. */
  List<String> objections(Baseline main, Map<String, Long> mustBeZero) {
    var reasons = new ArrayList<String>();
    double recall = heldOut().recall();
    if (!(recall >= ENOUGH)) reasons.add("Recall at 4 is %.3f. It must be at least %.2f.".formatted(recall, ENOUGH));
    if (!(recall >= main.recallAt4() - MAY_FALL)) reasons.add("Recall at 4 is %.3f. On main it is %.3f, and it may fall by %.2f at most.".formatted(recall, main.recallAt4(), MAY_FALL));
    mustBeZero.forEach((what, count) -> { if (count != 0) reasons.add("%s: %d. It must be 0.".formatted(what, count)); });
    return reasons;
  }
}
