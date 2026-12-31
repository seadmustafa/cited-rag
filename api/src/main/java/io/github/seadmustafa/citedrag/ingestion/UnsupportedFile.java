package io.github.seadmustafa.citedrag.ingestion;

/** It is not a PDF, a Word document (.docx) or Markdown. */
public class UnsupportedFile extends RuntimeException {
  UnsupportedFile(String reason) { super(reason); }
}
