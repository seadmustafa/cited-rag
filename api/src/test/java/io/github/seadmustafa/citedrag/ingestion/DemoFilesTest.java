package io.github.seadmustafa.citedrag.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.models.LocalEmbedding;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripperByArea;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the demo files and compares every passage with the text they were made from. Chrome made the PDFs, not this project. */
class DemoFilesTest {
  static final Path DEMO = Path.of("..", "demo");
  static LocalEmbedding model;

  @BeforeAll static void load() throws Exception { model = new LocalEmbedding(); }
  @AfterAll static void close() throws Exception { model.close(); }

  static Stream<String> files() throws Exception { return JsonMapper.shared().readTree(Files.readString(DEMO.resolve("written.json"))).propertyNames().stream(); }

  @ParameterizedTest(name = "{0}")
  @MethodSource("files")
  void everySectionBecomesOnePassageOnItsPage(String name) throws Exception {
    var written = JsonMapper.shared().readTree(Files.readString(DEMO.resolve("written.json"))).get(name);
    var file = Files.readAllBytes(DEMO.resolve("files").resolve(name));
    var layout = Parsers.read(FileKind.recognise(name, file), file, 500);
    var passages = Splitter.split(layout, model::tokens);
    // Markdown has no pages of its own, so there the order is compared and not the page.
    boolean paged = !name.endsWith(".md");
    int next = 0, page = 0;
    for (var sections : written) {
      page++;
      for (var section : sections) {
        var passage = passages.get(next++);
        assertThat(passage.body()).isEqualTo(expected(section));
        assertThat(passage.headingPath()).endsWith(" › " + section.get("heading").asString());
        assertThat(passage.table()).isEqualTo(section.has("table"));
        if (paged) assertThat(passage.page()).isEqualTo(page);
      }
    }
    assertThat(passages).hasSize(next);
    if (paged) assertThat(layout.pages()).hasSize(written.size());
    theBoxesHoldTheirText(layout.readingCopy() == null ? file : layout.readingCopy(), layout, passages);
  }

  static String expected(JsonNode section) {
    var text = new StringBuilder(section.get("text").asString());
    if (section.has("table")) for (var row : section.get("table")) text.append('\n').append(String.join(" | ", row.valueStream().map(JsonNode::asString).toList()));
    return text.toString();
  }

  /** Cuts each box out of the page and reads what is inside. This is where the yellow stroke will land. */
  static void theBoxesHoldTheirText(byte[] pdf, Layout layout, List<Splitter.Passage> passages) throws Exception {
    try (var document = Loader.loadPDF(pdf)) {
      for (var passage : passages) {
        var page = layout.pages().get(passage.page() - 1);
        var found = new StringBuilder();
        for (var box : passage.boxes()) {
          assertThat(box.x()).isNotNegative();
          assertThat(box.x() + box.w()).isLessThanOrEqualTo(page.width());
          assertThat(box.y() + box.h()).isLessThanOrEqualTo(page.height());
          var cut = new PDFTextStripperByArea();
          cut.setSortByPosition(true);
          cut.addRegion("box", new java.awt.geom.Rectangle2D.Float(box.x() - 0.5f, box.y(), box.w() + 1, box.h()));
          cut.extractRegions(document.getPage(passage.page() - 1));
          found.append(cut.getTextForRegion("box"));
        }
        assertThat(letters(found.toString())).isEqualTo(letters(passage.body()));
      }
    }
  }
  static String letters(String text) { return text.replaceAll("[\\s|‐-]", ""); }
}
