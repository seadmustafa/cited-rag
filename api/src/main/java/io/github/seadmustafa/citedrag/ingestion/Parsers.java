package io.github.seadmustafa.citedrag.ingestion;

final class Parsers {
  private Parsers() {}

  static Layout read(FileKind kind, byte[] file, int maxPages) {
    return switch (kind) {
      case PDF -> new PdfParser(maxPages).parse(file);
      case WORD -> new WordParser(maxPages).parse(file);
      case MARKDOWN -> new MarkdownParser().parse(file);
    };
  }
}
