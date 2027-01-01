package io.github.seadmustafa.citedrag.ingestion;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Two versions of a document, passage by passage. Passages are matched by heading and text, then by heading, then by
 * the words they share, so one with a new heading is still found.
 */
public final class Comparison {
  public enum Kind { SAME, CHANGED, ADDED, REMOVED; @JsonValue String code() { return name().toLowerCase(Locale.ROOT); } }
  /** @param own only this version has these words */
  public record Words(String text, boolean own) {}
  /** @param before null for an added passage
   *  @param after null for a removed one */
  public record Change(Kind kind, String heading, List<Words> before, List<Words> after) {}

  /** @param path all the headings above it */
  record Passage(String path, String text) {
    String heading() { return Library.lastHeading(path); }
    private Set<String> vocabulary() { return new HashSet<>(Arrays.asList(text.toLowerCase(Locale.ROOT).split("\\W+"))); }
  }

  /** Above this many pairs, a moved passage with a new heading counts as removed and added. Otherwise a large file could keep the server busy. */
  private static final int MOST_PAIRS = 250_000;
  /** Longer texts are compared as a whole. */
  private static final int MOST_WORDS = 2_000;

  private Comparison() {}

  static List<Change> of(List<Passage> old, List<Passage> now) {
    var partner = new Integer[now.size()];
    var taken = new boolean[old.size()];
    match(old, now, partner, taken, (a, b) -> a.equals(b));
    match(old, now, partner, taken, (a, b) -> a.path().equals(b.path()));
    match(old, now, partner, taken, (a, b) -> a.heading().equals(b.heading()) && !a.heading().isEmpty());
    matchByWords(old, now, partner, taken);

    var changes = new ArrayList<Change>();
    // A removed passage goes back where it stood: after the one that came before it.
    var removedAfter = new HashMap<Integer, List<Change>>();
    int last = -1;
    for (int i = 0; i < old.size(); i++) {
      if (taken[i]) { last = i; continue; }
      removedAfter.computeIfAbsent(last, _ -> new ArrayList<>()).add(new Change(Kind.REMOVED, old.get(i).heading(), List.of(new Words(old.get(i).text(), true)), null));
    }
    changes.addAll(removedAfter.getOrDefault(-1, List.of()));
    for (int j = 0; j < now.size(); j++) {
      var b = now.get(j);
      if (partner[j] == null) { changes.add(new Change(Kind.ADDED, b.heading(), null, List.of(new Words(b.text(), true)))); continue; }
      var a = old.get(partner[j]);
      var same = a.text().equals(b.text()) && a.heading().equals(b.heading());
      changes.add(same ? new Change(Kind.SAME, b.heading(), List.of(new Words(a.text(), false)), List.of(new Words(b.text(), false))) : words(a, b));
      changes.addAll(removedAfter.getOrDefault(partner[j], List.of()));
    }
    return changes;
  }

  private static void match(List<Passage> old, List<Passage> now, Integer[] partner, boolean[] taken, BiPredicate<Passage, Passage> alike) {
    // Both lists are mostly in the same order, so the search goes on where the last match was.
    int from = 0;
    for (int j = 0; j < now.size(); j++) {
      if (partner[j] != null) continue;
      for (int k = 0; k < old.size(); k++) {
        int i = (from + k) % old.size();
        if (taken[i] || !alike.test(old.get(i), now.get(j))) continue;
        partner[j] = i;
        taken[i] = true;
        from = i + 1;
        break;
      }
    }
  }

  private static void matchByWords(List<Passage> old, List<Passage> now, Integer[] partner, boolean[] taken) {
    Map<Integer, Set<String>> left = new HashMap<>();
    for (int i = 0; i < old.size(); i++) if (!taken[i]) left.put(i, old.get(i).vocabulary());
    long open = Arrays.stream(partner).filter(p -> p == null).count();
    if (open * left.size() > MOST_PAIRS) return;
    for (int j = 0; j < now.size(); j++) {
      if (partner[j] != null) continue;
      var words = now.get(j).vocabulary();
      double best = 0.5;
      for (var candidate : left.entrySet()) {
        long shared = words.stream().filter(candidate.getValue()::contains).count();
        double share = (double) shared / Math.max(words.size(), candidate.getValue().size());
        if (share > best) { best = share; partner[j] = candidate.getKey(); }
      }
      if (partner[j] != null) { taken[partner[j]] = true; left.remove(partner[j]); }
    }
  }

  /** The longest run of words that both have, kept in order. */
  private static Change words(Passage a, Passage b) {
    var x = a.text().split("\\s+");
    var y = b.text().split("\\s+");
    if (x.length > MOST_WORDS || y.length > MOST_WORDS) return new Change(Kind.CHANGED, b.heading(), List.of(new Words(a.text(), true)), List.of(new Words(b.text(), true)));
    var best = new short[x.length + 1][y.length + 1];
    for (int i = x.length - 1; i >= 0; i--)
      for (int j = y.length - 1; j >= 0; j--) best[i][j] = x[i].equals(y[j]) ? (short) (best[i + 1][j + 1] + 1) : (short) Math.max(best[i + 1][j], best[i][j + 1]);
    var before = new ArrayList<Words>();
    var after = new ArrayList<Words>();
    for (int i = 0, j = 0; i < x.length || j < y.length; ) {
      if (i < x.length && j < y.length && x[i].equals(y[j])) { add(before, x[i++], false); add(after, y[j++], false); }
      else if (j >= y.length || i < x.length && best[i + 1][j] >= best[i][j + 1]) add(before, x[i++], true);
      else add(after, y[j++], true);
    }
    return new Change(Kind.CHANGED, b.heading(), before, after);
  }
  private static void add(List<Words> to, String word, boolean own) {
    if (!to.isEmpty() && to.getLast().own() == own) to.set(to.size() - 1, new Words(to.getLast().text() + " " + word, own));
    else to.add(new Words(word, own));
  }
}
