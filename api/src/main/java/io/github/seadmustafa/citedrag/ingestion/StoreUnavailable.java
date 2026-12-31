package io.github.seadmustafa.citedrag.ingestion;

public class StoreUnavailable extends RuntimeException {
  StoreUnavailable(Throwable cause) { super("The file store does not answer", cause); }
}
