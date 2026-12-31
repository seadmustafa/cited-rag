package io.github.seadmustafa.citedrag.retrieval;

import java.util.List;
import java.util.UUID;

/** Every step of one search, so that a person can see why a passage was found. Best first. */
public record Trace(List<Hit> meaning, List<Hit> words, List<Hit> merged, List<Found> kept) {
  /** The scores of two steps cannot be compared with each other. */
  public record Hit(UUID passageId, int rank, double score) {}
  public record Found(UUID passageId, UUID documentId, String title, int version, int page, String heading, String text) {}
}
