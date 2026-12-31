package io.github.seadmustafa.citedrag.ingestion;

/** The file cannot become a document. The message is written for the person who added it. */
class Unreadable extends RuntimeException {
  Unreadable(String reason) { super(reason); }
  Unreadable(String reason, Throwable cause) { super(reason, cause); }
}
