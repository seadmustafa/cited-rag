package io.github.seadmustafa.citedrag.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STBrType;

/** Files that are difficult, damaged or unfriendly. */
class ParsersTest {
  static byte[] trial(String name) throws Exception { return Files.readAllBytes(Path.of("..", "demo", "trial", name)); }
  /** Every block on a line, with a sign for its kind. */
  static List<String> told(Layout.Page page) {
    return page.blocks().stream().map(b -> switch (b) {
      case Layout.Heading h -> "#".repeat(h.level()) + " " + h.text();
      case Layout.Text t -> t.text();
      case Layout.Table t -> t.rows().stream().map(Layout.Row::text).collect(Collectors.joining(" // "));
    }).toList();
  }

  @Test
  void aDifficultPageIsReadInOrder() throws Exception {
    var pages = new PdfParser(10).parse(trial("tricky.pdf")).pages();
    assertThat(told(pages.get(0))).containsExactly(
      "# A title that is long enough to need a second line on this page, because titles are like that",
      "## Two columns",
      "The left column begins here and describes the responsibilities of the harbourmaster in considerable detail, including the administration of berths, the organisation of pilotage and the communication with approaching vessels. Extraordinary circumstances require extraordinary documentation. The first column carries on for several lines so that nobody can mistake it for a cell of a table, however hopeful the algorithm may be.",
      "The right column follows after it. Environmental considerations influence the scheduling of maintenance, particularly during nesting season, when construction noise is prohibited between midnight and early morning. Off-hire periods are recorded separately, and every off-hire period is confirmed by the superintendent.",
      "## Lists", "1. Close the inner ramp.", "2. Call the bridge and wait for an answer.", 
      // Chrome draws the dots of this list as shapes, so nothing in the file says that there are two items.
      "Bring a lamp. Bring a radio.",
      "### Bold line as a heading",
      "A document without styles often marks its headings with nothing but bold letters.");
    assertThat(told(pages.get(1))).containsExactly("## Table with long cells",
      "Part | What to check | Days // Pump | Listen for noise, look for leaks around the seal and read the pressure at the outlet. | 7 // Valve | Open and close it once. | 30 // Hose | Look for cracks along the whole length, and replace the hose if any are found. | 365");
  }

  @Test
  void aScanIsRefusedWithAReason() throws Exception {
    var file = trial("scan.pdf");
    assertThatThrownBy(() -> new PdfParser(10).parse(file)).isInstanceOf(Unreadable.class).hasMessageContaining("pictures with no text");
  }

  @Test
  void aLongFileIsRefused() throws Exception {
    var file = trial("tricky.pdf");
    assertThatThrownBy(() -> new PdfParser(1).parse(file)).isInstanceOf(Unreadable.class).hasMessageContaining("The limit is 1");
  }

  @Test
  void aFileWithAPasswordIsRefused() throws Exception {
    var out = new ByteArrayOutputStream();
    try (var pdf = Loader.loadPDF(trial("tricky.pdf"))) {
      pdf.protect(new StandardProtectionPolicy("a", "b", new AccessPermission()));
      pdf.save(out);
    }
    assertThatThrownBy(() -> new PdfParser(10).parse(out.toByteArray())).isInstanceOf(Unreadable.class).hasMessageContaining("password");
  }

  @ParameterizedTest
  @ValueSource(strings = {"x.pdf", "x.docx"})
  void aDamagedFileIsRefused(String name) {
    var file = ((name.endsWith("pdf") ? "%PDF-1.7\n" : "PK\u0003\u0004") + "and then nothing that makes sense").getBytes(StandardCharsets.ISO_8859_1);
    var kind = FileKind.recognise(name, file);
    assertThatThrownBy(() -> Parsers.read(kind, file, 10)).isInstanceOf(Unreadable.class).hasMessageContaining("damaged");
  }

  @ParameterizedTest(name = "{0} with {1}")
  @CsvSource({"a.pdf,%PDF-1.7,PDF", "a.PDF,%PDF-1.7,PDF", "a.pdf,<html>,", "a.docx,%PDF-1.7,", "a.md,# Hello,MARKDOWN", "a.exe,%PDF-1.7,", "pdf,%PDF-1.7,PDF", "a,hello,"})
  void theContentDecidesWhatAFileIs(String name, String start, FileKind kind) { assertThat(FileKind.recognise(name, start.getBytes(StandardCharsets.UTF_8))).isEqualTo(kind); }

  @Test
  void aWordFileKeepsItsPagesAndLeavesOutWhatWasDeleted() throws Exception {
    var out = new ByteArrayOutputStream();
    try (var word = new XWPFDocument()) {
      var first = word.createParagraph();
      first.createRun().setText("Kept. ");
      var gone = first.getCTP().addNewDel();
      gone.setAuthor("x");
      gone.addNewR().addNewDelText().setStringValue("Deleted. ");
      first.createRun().setText("On page one,");
      // Word's own note that a page ended in the middle of this paragraph.
      first.getCTP().addNewR().addNewLastRenderedPageBreak();
      first.createRun().setText("and on page two. ");
      var last = word.createParagraph().createRun();
      last.getCTR().addNewBr().setType(STBrType.PAGE);
      last.setText("Page three: ëç Ж 漢.");
      word.write(out);
    }
    var layout = new WordParser(10).parse(out.toByteArray());
    assertThat(layout.pages().stream().map(ParsersTest::told)).containsExactly(List.of("Kept. On page one,"), List.of("and on page two."), List.of("Page three: ëç Ж 漢."));
    try (var copy = Loader.loadPDF(layout.readingCopy())) { assertThat(copy.getNumberOfPages()).isEqualTo(3); }
  }

  @Test
  void markdownIsDividedIntoPagesAndLosesNothing() {
    var text = "# Rules\n\n" + "Every *sentence* of [this](http://x.example) paragraph counts. ".repeat(150) + "\n\n- one\n- two\n\n3. three\n\n| A | B |\n|---|---|\n" + "| cell | another |\n".repeat(80);
    var pages = new MarkdownParser().parse(text.getBytes(StandardCharsets.UTF_8)).pages();
    assertThat(pages).hasSizeGreaterThan(3);
    var all = pages.stream().flatMap(p -> p.blocks().stream()).toList();
    assertThat(all.stream().filter(Layout.Text.class::isInstance).map(b -> ((Layout.Text) b).text()).collect(Collectors.joining(" ")))
      .isEqualTo("Every sentence of this paragraph counts. ".repeat(150) + "• one • two 3. three");
    var tables = all.stream().filter(Layout.Table.class::isInstance).map(b -> ((Layout.Table) b).rows()).toList();
    assertThat(tables).hasSizeGreaterThan(1).allSatisfy(rows -> assertThat(rows.getFirst().text()).isEqualTo("A | B"));
    assertThat(tables.stream().mapToInt(rows -> rows.size() - 1).sum()).isEqualTo(80);
    for (var page : pages) for (var block : page.blocks()) if (block instanceof Layout.Table t) for (var row : t.rows()) assertThat(row.box().y() + row.box().h()).isLessThanOrEqualTo(page.height());
  }
}
