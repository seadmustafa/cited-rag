package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.ingestion.Layout.Block;
import io.github.seadmustafa.citedrag.ingestion.Layout.Heading;
import io.github.seadmustafa.citedrag.ingestion.Layout.Row;
import io.github.seadmustafa.citedrag.ingestion.Layout.Table;
import io.github.seadmustafa.citedrag.ingestion.Layout.Text;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFSDT;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * A Word file knows its headings, but not its pages. Word leaves a note where its own pages ended
 * the last time it was saved. If those notes are there, page numbers agree with what the author saw.
 */
final class WordParser {
  private static final String BREAK = "\f";
  private static final Pattern HEADING = Pattern.compile("(?:heading|überschrift|titre|kapitel)\\s*(\\d)", Pattern.CASE_INSENSITIVE);

  private final int maxPages;
  WordParser(int maxPages) { this.maxPages = maxPages; }

  private static final class Reading {
    final List<List<Block>> pages = new ArrayList<>(List.of(new ArrayList<>()));
    final Map<BigInteger, int[]> counters = new HashMap<>();
    boolean pagesFromWord;
    void add(Block block) { pages.getLast().add(block); }
    void nextPage() { if (!pages.getLast().isEmpty()) pages.add(new ArrayList<>()); }
  }

  Layout parse(byte[] file) {
    try (var word = new XWPFDocument(new ByteArrayInputStream(file))) {
      var reading = new Reading();
      for (var element : word.getBodyElements()) read(element, reading);
      if (reading.pages.getLast().isEmpty()) reading.pages.removeLast();
      if (reading.pages.isEmpty()) throw new Unreadable("There is no text in this file.");
      if (reading.pages.size() > maxPages) throw new Unreadable("The file has " + reading.pages.size() + " pages. The limit is " + maxPages + ".");
      return Typesetter.set(reading.pages, reading.pagesFromWord);
    } catch (Unreadable e) {
      throw e;
    } catch (IOException | RuntimeException e) {
      // POI reports damage, password protection and unreasonable compression in many different ways.
      throw new Unreadable("The file is damaged, or it is not a Word document.", e);
    }
  }

  private void read(IBodyElement element, Reading to) {
    switch (element) {
      case XWPFParagraph p -> paragraph(p, to);
      case XWPFTable t -> table(t, to);
      case XWPFSDT s -> { for (var line : s.getContent().getText().split("\n")) text(line, to); }
      default -> { }
    }
  }

  private static void paragraph(XWPFParagraph p, Reading to) {
    if (startsPage(p)) to.nextPage();
    var parts = letters(p, to).split(BREAK, -1);
    int level = level(p);
    var mark = number(p, to);
    for (int i = 0; i < parts.length; i++) {
      if (i > 0) to.nextPage();
      var text = Layout.clean(parts[i]);
      if (text.isEmpty()) continue;
      text = mark + text;
      mark = "";
      if (level > 0 && text.length() <= 200) to.add(new Heading(level, text));
      else to.add(new Text(text, List.of()));
    }
  }
  /** POI's own isPageBreak() misses the usual form of this setting, the one without a value. */
  private static boolean startsPage(XWPFParagraph p) {
    var settings = p.getCTP().getPPr();
    if (settings == null || !settings.isSetPageBreakBefore()) return false;
    var setting = (Element) settings.getPageBreakBefore().getDomNode();
    return !List.of("false", "0", "off").contains(setting.getAttributeNS(setting.getNamespaceURI(), "val"));
  }

  private static void text(String line, Reading to) {
    var clean = Layout.clean(line);
    if (!clean.isEmpty()) to.add(new Text(clean, List.of()));
  }

  /** The text as it stands now: without what was deleted with changes tracked. */
  private static String letters(XWPFParagraph p, Reading to) {
    var out = new StringBuilder();
    letters(p.getCTP().getDomNode(), out, to);
    return out.toString();
  }
  private static void letters(Node node, StringBuilder out, Reading to) {
    for (var child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
      if (!(child instanceof Element e)) continue;
      switch (e.getLocalName()) {
        case "t" -> { for (var t = e.getFirstChild(); t != null; t = t.getNextSibling()) if (t.getNodeType() == Node.TEXT_NODE) out.append(t.getNodeValue()); }
        case "tab", "cr" -> out.append(' ');
        case "noBreakHyphen" -> out.append('-');
        case "br" -> out.append("page".equals(e.getAttributeNS(e.getNamespaceURI(), "type")) ? BREAK : " ");
        case "lastRenderedPageBreak" -> { out.append(BREAK); to.pagesFromWord = true; }
        // Deleted text, properties, and the second copy of a drawing for old versions of Word.
        case "del", "moveFrom", "pPr", "rPr", "Fallback", "instrText" -> { }
        default -> letters(e, out, to);
      }
    }
  }

  private static int level(XWPFParagraph p) {
    var style = p.getStyleID() == null || p.getDocument().getStyles() == null ? null : p.getDocument().getStyles().getStyle(p.getStyleID());
    var name = style == null || style.getName() == null ? String.valueOf(p.getStyleID()) : style.getName();
    if (name.equalsIgnoreCase("title")) return 1;
    var match = HEADING.matcher(name);
    // The title is the highest, so "heading 1" comes second.
    return match.find() ? Integer.parseInt(match.group(1)) + 1 : 0;
  }

  /** Word counts "11.2" itself and does not store it. People cite by these numbers, so they are counted here. */
  private static String number(XWPFParagraph p, Reading to) {
    if (p.getNumID() == null || p.getNumID().signum() == 0) return "";
    int level = p.getNumIlvl() == null ? 0 : p.getNumIlvl().intValue();
    var format = String.valueOf(p.getNumFmt());
    var pattern = p.getNumLevelText();
    if (format.equals("bullet") || pattern == null || level > 8) return "• ";
    if (format.equals("none")) return "";
    var counters = to.counters.computeIfAbsent(p.getNumID(), _ -> new int[9]);
    counters[level]++;
    for (int i = level + 1; i < 9; i++) counters[i] = 0;
    for (int i = 0; i <= level; i++) pattern = pattern.replace("%" + (i + 1), i == level ? spelled(Math.max(1, counters[i]), format) : String.valueOf(Math.max(1, counters[i])));
    return pattern.strip() + " ";
  }
  private static String spelled(int n, String format) {
    return switch (format) {
      case "lowerLetter", "upperLetter" -> {
        var letter = String.valueOf((char) ('a' + (n - 1) % 26));
        yield format.startsWith("upper") ? letter.toUpperCase(Locale.ROOT) : letter;
      }
      case "lowerRoman", "upperRoman" -> {
        var out = new StringBuilder();
        int rest = n;
        int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] signs = {"m", "cm", "d", "cd", "c", "xc", "l", "xl", "x", "ix", "v", "iv", "i"};
        for (int i = 0; i < values.length; i++) for (; rest >= values[i]; rest -= values[i]) out.append(signs[i]);
        yield format.startsWith("upper") ? out.toString().toUpperCase(Locale.ROOT) : out.toString();
      }
      default -> String.valueOf(n);
    };
  }

  private static void table(XWPFTable table, Reading to) {
    var rows = new ArrayList<Row>();
    for (var row : table.getRows()) {
      var cells = new ArrayList<String>();
      for (var cell : row.getTableCells()) {
        var text = new StringBuilder();
        for (var p : cell.getParagraphs()) text.append(letters(p, to).replace(BREAK, " ")).append(' ');
        for (var inner : cell.getTables()) text.append(inner.getText()).append(' ');
        cells.add(Layout.clean(text.toString()));
      }
      if (cells.stream().anyMatch(c -> !c.isEmpty())) rows.add(new Row(cells, null));
    }
    if (rows.isEmpty()) return;
    // A table with one column is a frame around ordinary text.
    if (rows.stream().allMatch(r -> r.cells().size() == 1)) rows.forEach(r -> text(r.cells().getFirst(), to));
    else to.add(new Table(rows));
  }
}
