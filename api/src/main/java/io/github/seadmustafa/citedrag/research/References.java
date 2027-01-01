package io.github.seadmustafa.citedrag.research;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/** Where a passage sends its reader, by a fixed rule. The text of a document decides nothing else in research. */
final class References {
  private References() {}

  /** @param kind clause, section, article or item */
  record Reference(String kind, String number) {
    @Override public String toString() { return kind + " " + number; }
  }

  private static final String NUMBER = "\\d{1,3}(?:\\.\\d{1,3})*";
  private static final Pattern REFERENCE = Pattern.compile("\\b(clause|section|article|item)s?\\s+(" + NUMBER + "(?:(?:\\s*,\\s*|\\s+(?:and|or|to)\\s+)" + NUMBER + "\\b)*)", Pattern.CASE_INSENSITIVE);
  private static final Pattern OWN_NUMBER = Pattern.compile("^(?:[A-Za-z]+ )?(" + NUMBER + ")[.:)]?(?: |$)");

  static List<Reference> in(String text) {
    var found = new LinkedHashSet<Reference>();
    for (var m = REFERENCE.matcher(text); m.find(); )
      for (var n = Pattern.compile(NUMBER).matcher(m.group(2)); n.find(); ) found.add(new Reference(m.group(1).toLowerCase(java.util.Locale.ROOT), n.group()));
    return new ArrayList<>(found);
  }

  /** Numbers only. A heading is text from a document, and it would outlive the document in the history. */
  static String because(Reference to, String headingPath) {
    var own = OWN_NUMBER.matcher(headingPath.substring(headingPath.lastIndexOf('›') + 1).strip());
    return own.find() ? "%s%s %s refers to it".formatted(to.kind().substring(0, 1).toUpperCase(java.util.Locale.ROOT), to.kind().substring(1), own.group(1)) : "A passage found before refers to it";
  }
}
