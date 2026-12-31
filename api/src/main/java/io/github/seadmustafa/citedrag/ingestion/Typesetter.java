package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.ingestion.Layout.Block;
import io.github.seadmustafa.citedrag.ingestion.Layout.Box;
import io.github.seadmustafa.citedrag.ingestion.Layout.Heading;
import io.github.seadmustafa.citedrag.ingestion.Layout.Line;
import io.github.seadmustafa.citedrag.ingestion.Layout.Page;
import io.github.seadmustafa.citedrag.ingestion.Layout.Row;
import io.github.seadmustafa.citedrag.ingestion.Layout.Table;
import io.github.seadmustafa.citedrag.ingestion.Layout.Text;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/**
 * Word and Markdown files have no fixed pages, so there would be no place for the stroke to land.
 * This sets them as a plain PDF, the reading copy, and knows where every line went.
 */
final class Typesetter {
  private static final float WIDTH = 595, HEIGHT = 842, MARGIN = 62, SIZE = 11, LEADING = 1.45f;

  /** Text that starts at {@code start} in its block. */
  private record Piece(String text, int start) {}
  private record Placed(String text, float x, float y, float size) {}

  /** Blocks without positions. {@code fixed} means that the pages are the author's, and must not be divided again. */
  static Layout set(List<List<Block>> pages, boolean fixed) {
    try (var pdf = new PDDocument(); var file = Typesetter.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
      return new Typesetter(pdf, PDType0Font.load(pdf, file), fixed).run(pages);
    } catch (IOException e) { throw new UncheckedIOException(e); }
  }

  private final PDDocument pdf;
  private final PDType0Font font;
  private final boolean fixed;
  private final Map<Integer, Boolean> drawable = new HashMap<>();
  private final List<Page> done = new ArrayList<>();
  private List<Block> blocks = new ArrayList<>();
  private List<Placed> placed = new ArrayList<>();
  private float y = MARGIN;

  private Typesetter(PDDocument pdf, PDType0Font font, boolean fixed) {
    this.pdf = pdf;
    this.font = font;
    this.fixed = fixed;
  }

  private Layout run(List<List<Block>> pages) throws IOException {
    for (var page : pages) {
      for (var block : page) {
        switch (block) {
          case Heading h -> heading(h);
          case Text t -> text(t);
          case Table t -> table(t);
        }
      }
      finishPage();
    }
    var bytes = new ByteArrayOutputStream();
    pdf.save(bytes);
    return new Layout(List.copyOf(done), bytes.toByteArray());
  }

  private void heading(Heading h) throws IOException {
    float size = h.level() == 1 ? 18 : h.level() == 2 ? 14 : 12;
    var lines = wrap(h.text(), size, WIDTH - 2 * MARGIN);
    // Together with at least two lines of what follows.
    room(lines.size() * size * LEADING + 2 * SIZE * LEADING + 10);
    if (y > MARGIN) y += 8;
    for (var line : lines) place(line.text(), MARGIN, size);
    y += 3;
    blocks.add(h);
  }

  private void text(Text t) throws IOException {
    var lines = new ArrayList<Line>();
    int from = 0;
    for (var piece : wrap(t.text(), SIZE, WIDTH - 2 * MARGIN)) {
      if (full(SIZE * LEADING) && !lines.isEmpty()) {
        // The paragraph is divided here. Each part becomes a block of its own page.
        blocks.add(part(t.text(), from, piece.start(), lines));
        from = piece.start();
        lines = new ArrayList<>();
      }
      room(SIZE * LEADING);
      lines.add(new Line(piece.start() - from, piece.start() + piece.text().length() - from, place(piece.text(), MARGIN, SIZE)));
    }
    if (!lines.isEmpty()) blocks.add(part(t.text(), from, t.text().length(), lines));
    y += 6;
  }
  private static Text part(String text, int from, int to, List<Line> lines) { return new Text(text.substring(from, to).stripTrailing(), lines); }

  private void table(Table t) throws IOException {
    int columns = t.rows().stream().mapToInt(r -> r.cells().size()).max().orElse(1);
    float width = (WIDTH - 2 * MARGIN) / columns;
    var rows = new ArrayList<Row>();
    for (var row : t.rows()) {
      if (full(height(row, width)) && !rows.isEmpty()) {
        blocks.add(new Table(rows));
        finishPage();
        // A row without its header means nothing, so the next page gets the header too.
        rows = new ArrayList<>(List.of(place(t.rows().getFirst(), width)));
      }
      room(height(row, width));
      rows.add(place(row, width));
    }
    blocks.add(new Table(rows));
    y += 8;
  }

  private float height(Row row, float width) throws IOException {
    int lines = 1;
    for (var cell : row.cells()) lines = Math.max(lines, wrap(cell, SIZE, width - 8).size());
    return lines * SIZE * LEADING + 4;
  }
  private Row place(Row row, float width) throws IOException {
    float top = y, height = height(row, width);
    for (int c = 0; c < row.cells().size(); c++) {
      y = top;
      for (var piece : wrap(row.cells().get(c), SIZE, width - 8)) place(piece.text(), MARGIN + c * width, SIZE);
    }
    y = top + height;
    return new Row(row.cells(), new Box(MARGIN, top, WIDTH - 2 * MARGIN, height));
  }

  private boolean full(float height) { return !fixed && y + height > HEIGHT - MARGIN; }
  private void room(float height) throws IOException { if (full(height) && y > MARGIN) finishPage(); }

  private Box place(String text, float x, float size) throws IOException {
    float top = y;
    placed.add(new Placed(text, x, y + size, size));
    y += size * LEADING;
    return new Box(x, top + 0.18f * size, width(text, size), 1.06f * size);
  }

  /** A page the author made can be longer than A4 in our type. Then the paper is longer, so page numbers still agree. */
  private void finishPage() throws IOException {
    float height = Math.max(HEIGHT, y + MARGIN);
    var page = new PDPage(new PDRectangle(WIDTH, height));
    pdf.addPage(page);
    try (var out = new PDPageContentStream(pdf, page)) {
      for (var p : placed) {
        out.beginText();
        out.setFont(font, p.size());
        out.newLineAtOffset(p.x(), height - p.y());
        out.showText(shown(p.text()));
        out.endText();
      }
    }
    done.add(new Page(Math.round(WIDTH), Math.round(height), blocks));
    blocks = new ArrayList<>();
    placed = new ArrayList<>();
    y = MARGIN;
  }

  // ---- lines

  private List<Piece> wrap(String text, float size, float width) throws IOException {
    var lines = new ArrayList<Piece>();
    int start = 0;
    while (start < text.length()) {
      int end = start, next = start;
      while (next < text.length()) {
        int space = text.indexOf(' ', next + 1);
        if (space < 0) space = text.length();
        if (width(text.substring(start, space), size) > width) break;
        end = next = space;
      }
      if (end == start) {
        // One word wider than the line.
        for (end = start + 1; end < text.length() && text.charAt(end) != ' ' && width(text.substring(start, end + 1), size) <= width; ) end++;
        if (end < text.length() && Character.isLowSurrogate(text.charAt(end))) end++;
      }
      lines.add(new Piece(text.substring(start, end), start));
      start = end;
      while (start < text.length() && text.charAt(start) == ' ') start++;
    }
    return lines;
  }

  private float width(String text, float size) throws IOException { return font.getStringWidth(shown(text)) / 1000 * size; }

  /** A letter the font does not have is drawn as "?". The stored text keeps the real one. */
  private String shown(String text) {
    var out = new StringBuilder();
    text.codePoints().forEach(c -> out.appendCodePoint(drawable.computeIfAbsent(c, this::canDraw) ? c : '?'));
    return out.toString();
  }
  private boolean canDraw(int letter) {
    try {
      font.encode(Character.toString(letter));
      return true;
    } catch (IllegalArgumentException | IOException e) { return false; }
  }
}
