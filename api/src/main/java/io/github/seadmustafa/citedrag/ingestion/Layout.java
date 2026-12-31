package io.github.seadmustafa.citedrag.ingestion;

import java.util.List;
import java.util.regex.Pattern;

/** What every parser returns: pages with blocks in reading order, and where each line sits. */
record Layout(List<Page> pages, byte[] readingCopy) {
  /** Size and positions are in points, from the top left corner. */
  record Page(int width, int height, List<Block> blocks) {}
  record Box(float x, float y, float w, float h) {}
  /** {@code start} and {@code end} are positions in the text of the block. */
  record Line(int start, int end, Box box) {}

  sealed interface Block {}
  /** Level 1 is the highest. */
  record Heading(int level, String text) implements Block {}
  record Text(String text, List<Line> lines) implements Block {}
  record Table(List<Row> rows) implements Block {}
  record Row(List<String> cells, Box box) {
    String text() { return String.join(" | ", cells); }
  }

  private static final Pattern UNWANTED = Pattern.compile("[\\p{Cc}\\p{Co}\\p{Cn}&&[^\n]]");
  private static final Pattern SPACES = Pattern.compile("[\\s\\u00a0]+");

  /** Without control characters, which PostgreSQL refuses, and with single spaces. */
  static String clean(String text) { return SPACES.matcher(UNWANTED.matcher(text).replaceAll(" ")).replaceAll(" ").strip(); }
}
