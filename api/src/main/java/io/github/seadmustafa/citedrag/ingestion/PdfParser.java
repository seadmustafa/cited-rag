package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.ingestion.Layout.Block;
import io.github.seadmustafa.citedrag.ingestion.Layout.Box;
import io.github.seadmustafa.citedrag.ingestion.Layout.Heading;
import io.github.seadmustafa.citedrag.ingestion.Layout.Line;
import io.github.seadmustafa.citedrag.ingestion.Layout.Page;
import io.github.seadmustafa.citedrag.ingestion.Layout.Row;
import io.github.seadmustafa.citedrag.ingestion.Layout.Table;
import io.github.seadmustafa.citedrag.ingestion.Layout.Text;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * A PDF says where letters are, not what they mean. This rebuilds lines, rows, headings and tables
 * from size, weight and position. Text is read in the order of the file, which keeps columns apart.
 *
 * <pre>words → segments (a gap ends one) → rows of cells → headings, paragraphs and tables</pre>
 */
final class PdfParser {
  private final int maxPages;

  PdfParser(int maxPages) { this.maxPages = maxPages; }

  /** Some words on one baseline. {@code y} is the baseline, from the top of the page. */
  private record Segment(String text, float left, float right, float y, float size, boolean bold) {
    float top() { return y - 0.82f * size; }
    float bottom() { return y + 0.24f * size; }
  }

  /** Cells beside each other, each with one or more lines. Ordinary text is a row with one cell. */
  private static final class Cells {
    final List<List<Segment>> cells = new ArrayList<>();
    Cells(Segment first) { add(first); }
    void add(Segment first) { cells.add(new ArrayList<>(List.of(first))); }
    List<Segment> last() { return cells.getLast(); }
    List<Segment> all() { return cells.stream().flatMap(List::stream).toList(); }
    float top() { return (float) all().stream().mapToDouble(Segment::top).min().orElseThrow(); }
    float bottom() { return (float) all().stream().mapToDouble(Segment::bottom).max().orElseThrow(); }
    String text() { return String.join(" ", all().stream().map(Segment::text).toList()); }
    Box box() { return boxOf(all()); }
  }

  Layout parse(byte[] file) {
    try (var pdf = Loader.loadPDF(file)) {
      if (pdf.getNumberOfPages() > maxPages) throw new Unreadable("The file has " + pdf.getNumberOfPages() + " pages. The limit is " + maxPages + ".");
      var pages = new ArrayList<List<Cells>>();
      var reader = new Reader();
      for (int n = 1; n <= pdf.getNumberOfPages(); n++) pages.add(rows(reader.read(pdf, n)));
      if (pages.stream().flatMap(List::stream).mapToInt(r -> r.text().length()).sum() < 10L * pages.size())
        throw new Unreadable("The pages are pictures with no text. This file needs text recognition.");
      removeRepeated(pages, pdf);
      var style = Style.of(pages);
      var result = new ArrayList<Page>();
      for (int i = 0; i < pages.size(); i++) {
        var size = size(pdf, i);
        result.add(new Page(Math.round(size[0]), Math.round(size[1]), blocks(pages.get(i), style)));
      }
      return new Layout(result, null);
    } catch (InvalidPasswordException e) {
      throw new Unreadable("The file is protected by a password.");
    } catch (IOException e) {
      throw new Unreadable("The file is damaged, or it is not a PDF.", e);
    }
  }

  /** As the reader sees it, so a page that is turned has its sides exchanged. */
  private static float[] size(PDDocument pdf, int page) {
    var p = pdf.getPage(page);
    var box = p.getCropBox();
    return p.getRotation() % 180 == 0 ? new float[] {box.getWidth(), box.getHeight()} : new float[] {box.getHeight(), box.getWidth()};
  }

  // ---- words to segments

  private static final class Reader extends PDFTextStripper {
    private List<Segment> found;

    Reader() { setSuppressDuplicateOverlappingText(true); }

    List<Segment> read(PDDocument pdf, int page) throws IOException {
      found = new ArrayList<>();
      setStartPage(page);
      setEndPage(page);
      writeText(pdf, new OutputStreamWriter(OutputStream.nullOutputStream()));
      return found;
    }

    @Override
    protected void writeString(String text, List<TextPosition> letters) {
      var first = letters.getFirst();
      if (!upright(first)) return;
      var word = Layout.clean(text);
      if (word.isEmpty()) return;
      var last = letters.getLast();
      var size = Math.max(1, first.getYScale());
      var next = new Segment(word, first.getXDirAdj(), last.getXDirAdj() + last.getWidthDirAdj(), first.getYDirAdj(), size, bold(first));
      if (!found.isEmpty()) {
        var before = found.getLast();
        var gap = next.left() - before.right();
        if (Math.abs(before.y() - next.y()) < 0.35 * size && gap > -0.3 * size && gap < 1.8 * size) {
          found.set(found.size() - 1, new Segment(before.text() + (gap > 0.12 * size ? " " : "") + word, before.left(), next.right(), before.y(), Math.max(before.size(), size), before.bold() && next.bold()));
          return;
        }
      }
      found.add(next);
    }

    /** As the reader sees it, also on a page that is turned. Text across the page is a watermark or a stamp. */
    private boolean upright(TextPosition letter) {
      var m = letter.getTextMatrix();
      double angle = Math.toDegrees(Math.atan2(m.getShearY(), m.getScaleX()));
      return Math.abs(angle - 90 * Math.rint(angle / 90)) < 3 && Math.round(letter.getDir()) == getCurrentPage().getRotation();
    }

    private static boolean bold(TextPosition letter) {
      var font = letter.getFont();
      var descriptor = font.getFontDescriptor();
      return font.getName() != null && font.getName().matches("(?i).*(bold|black|heavy|semibd).*") || descriptor != null && (descriptor.isForceBold() || descriptor.getFontWeight() >= 600);
    }
  }

  // ---- segments to rows

  private static final Pattern MARKER = Pattern.compile("[•◦▪‣·*–-]|\\(?[\\dA-Za-z]{1,3}(\\.\\d+)*[.)]?");

  private static List<Cells> rows(List<Segment> segments) {
    var rows = new ArrayList<Cells>();
    for (var s : segments) {
      if (rows.isEmpty()) { rows.add(new Cells(s)); continue; }
      var row = rows.getLast();
      var cell = row.last();
      var before = cell.getLast();
      // To the right and at the height of the row: the next cell. A long cell is a column of text, not a cell.
      boolean beside = cell.size() <= 6 && s.left() > cell.stream().mapToDouble(Segment::right).max().orElseThrow()
        && s.y() > row.top() && s.y() < row.bottom() + 0.2 * s.size();
      // Straight below, in a row that has cells already: the text of the cell goes on.
      boolean below = row.cells.size() > 1 && s.y() - before.y() > 0.5 * s.size() && s.y() - before.y() < 1.5 * s.size()
        && s.left() < before.right() && s.right() > before.left();
      if (beside) row.add(s);
      else if (below) cell.add(s);
      else rows.add(new Cells(s));
    }
    // "•", "a)" or "11." with a wide gap behind it starts a line of text. It is not a table.
    for (var row : rows)
      if (row.cells.size() == 2 && row.cells.getFirst().size() == 1 && MARKER.matcher(row.cells.getFirst().getFirst().text()).matches() && row.last().size() == 1 && !numeric(row.last().getFirst().text())) {
        var mark = row.cells.getFirst().getFirst();
        var text = row.last().getFirst();
        row.cells.clear();
        row.add(new Segment(mark.text() + " " + text.text(), mark.left(), text.right(), text.y(), text.size(), text.bold()));
      }
    return rows;
  }

  private static boolean numeric(String text) { return text.matches("[\\d.,%€$£ -]+"); }

  // ---- what stands at the top and bottom of most pages

  private static void removeRepeated(List<List<Cells>> pages, PDDocument pdf) {
    if (pages.size() < 2) return;
    var seen = new HashMap<String, Set<Integer>>();
    for (int i = 0; i < pages.size(); i++) for (var row : pages.get(i)) if (atTheEdge(row, size(pdf, i)[1])) seen.computeIfAbsent(shape(row), _ -> new HashSet<>()).add(i);
    for (int i = 0; i < pages.size(); i++) {
      var height = size(pdf, i)[1];
      pages.get(i).removeIf(row -> atTheEdge(row, height) && seen.get(shape(row)).size() >= Math.max(2, Math.ceil(0.6 * pages.size())));
    }
  }
  private static boolean atTheEdge(Cells row, float height) { return row.bottom() < 0.1 * height || row.top() > 0.9 * height; }
  private static String shape(Cells row) { return row.text().replaceAll("\\d+", "#"); }

  // ---- rows to blocks

  /** What is normal in this document, so that a heading can stand out from it. */
  private record Style(float body, boolean bold, List<Float> headings, Set<String> words) {
    static Style of(List<List<Cells>> pages) {
      var letters = new HashMap<Map.Entry<Float, Boolean>, Integer>();
      var words = new HashSet<String>();
      for (var page : pages) for (var row : page) for (var s : row.all()) {
        letters.merge(Map.entry(round(s.size()), s.bold()), s.text().length(), Integer::sum);
        for (var w : s.text().split(" ")) words.add(bare(w));
      }
      var usual = letters.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
      var draft = new Style(usual.getKey(), usual.getValue(), List.of(), words);
      var sizes = new TreeSet<Float>((a, b) -> Float.compare(b, a));
      for (var page : pages) for (var row : page) if (draft.isHeading(row)) sizes.add(round(row.last().getFirst().size()));
      return new Style(draft.body, draft.bold, List.copyOf(sizes), words);
    }

    boolean isHeading(Cells row) {
      if (row.cells.size() != 1 || row.last().size() != 1) return false;
      var s = row.last().getFirst();
      return s.text().length() <= 150 && s.text().chars().anyMatch(Character::isLetter) && !s.text().matches(".*[.,;:]")
        && (round(s.size()) >= 1.1 * body || s.bold() && !bold && round(s.size()) >= 0.95 * body);
    }
    int level(Segment s) { return Math.max(0, headings.indexOf(round(s.size()))) + 1; }
  }
  private static float round(float size) { return Math.round(size * 2) / 2f; }
  private static String bare(String word) { return word.replaceAll("^\\P{L}+|\\P{L}+$", "").toLowerCase(java.util.Locale.ROOT); }

  private static List<Block> blocks(List<Cells> rows, Style style) {
    var blocks = new ArrayList<Block>();
    for (int i = 0; i < rows.size(); ) {
      int end = i;
      while (end < rows.size() && rows.get(end).cells.size() > 1) end++;
      if (end - i >= 2) {
        blocks.add(table(rows.subList(i, end)));
        i = end;
        continue;
      }
      if (style.isHeading(rows.get(i))) {
        var first = rows.get(i).last().getFirst();
        var text = new StringBuilder(first.text());
        // A long heading goes on in the next line.
        for (i++; i < rows.size() && style.isHeading(rows.get(i)) && sameStyle(first, rows.get(i)) && follows(rows.get(i - 1), rows.get(i), 1.4); i++) text.append(' ').append(rows.get(i).text());
        blocks.add(new Heading(style.level(first), text.toString()));
        continue;
      }
      int start = i++;
      while (i < rows.size() && rows.get(i).cells.size() == 1 && !style.isHeading(rows.get(i)) && follows(rows.get(i - 1), rows.get(i), 1.75) && !startsItem(rows.get(i))) i++;
      blocks.add(paragraph(rows.subList(start, i), style.words()));
    }
    return blocks;
  }

  private static boolean sameStyle(Segment a, Cells b) { return round(a.size()) == round(b.last().getFirst().size()); }
  private static boolean startsItem(Cells row) { return row.text().matches("([•◦▪‣]|\\(?[a-z0-9]{1,2}\\)|\\d{1,3}\\.) .*"); }
  private static boolean follows(Cells above, Cells below, double lines) {
    var a = above.last().getLast();
    var b = below.cells.getFirst().getFirst();
    return b.y() > a.y() && b.y() - a.y() < lines * Math.max(a.size(), b.size());
  }

  private static Text paragraph(List<Cells> rows, Set<String> words) {
    var text = new StringBuilder();
    var lines = new ArrayList<Line>();
    for (var row : rows) {
      if (!text.isEmpty() && !joinedAtHyphen(text, row.text(), words)) text.append(' ');
      int start = text.length();
      text.append(row.text());
      lines.add(new Line(start, text.length(), row.box()));
    }
    // A hyphen that was taken away made the line before one letter shorter.
    for (int i = 0; i + 1 < lines.size(); i++) if (lines.get(i).end() > lines.get(i + 1).start()) lines.set(i, new Line(lines.get(i).start(), lines.get(i + 1).start(), lines.get(i).box()));
    return new Text(text.toString(), lines);
  }

  /** Puts a divided word together again. "off-" and "hire" stay "off-hire" when the document writes it so elsewhere. */
  private static boolean joinedAtHyphen(StringBuilder text, String next, Set<String> words) {
    char last = text.charAt(text.length() - 1);
    if (last != '-' && last != '\u2010' && last != '\u00ad' || text.length() < 2 || !Character.isLetter(text.charAt(text.length() - 2)) || !Character.isLowerCase(next.charAt(0))) return false;
    var before = text.substring(text.lastIndexOf(" ") + 1, text.length() - 1);
    var after = next.split(" ", 2)[0];
    if (last == '-' && words.contains(bare(before + "-" + after)) && !words.contains(bare(before + after))) return true;
    text.setLength(text.length() - 1);
    return true;
  }

  /** Cells go to the column they overlap most. The widest row says how many columns there are. */
  private static Table table(List<Cells> rows) {
    var widest = rows.stream().max(java.util.Comparator.comparingInt(r -> r.cells.size())).orElseThrow();
    var columns = widest.cells.stream().map(PdfParser::boxOf).toList();
    var result = new ArrayList<Row>();
    for (var row : rows) {
      var cells = new ArrayList<String>(java.util.Collections.nCopies(columns.size(), ""));
      for (var cell : row.cells) {
        var box = boxOf(cell);
        int best = 0;
        for (int c = 1; c < columns.size(); c++) if (overlap(box, columns.get(c)) > overlap(box, columns.get(best))) best = c;
        var text = String.join(" ", cell.stream().map(Segment::text).toList());
        cells.set(best, (cells.get(best) + " " + text).strip());
      }
      result.add(new Row(cells, row.box()));
    }
    return new Table(result);
  }
  /** Negative when they do not touch, and then the nearest wins. */
  private static float overlap(Box a, Box b) { return Math.min(a.x() + a.w(), b.x() + b.w()) - Math.max(a.x(), b.x()); }

  private static Box boxOf(List<Segment> all) {
    float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = 0, bottom = 0;
    for (var s : all) {
      left = Math.min(left, s.left());
      top = Math.min(top, s.top());
      right = Math.max(right, s.right());
      bottom = Math.max(bottom, s.bottom());
    }
    return new Box(left, top, right - left, bottom - top);
  }
}
