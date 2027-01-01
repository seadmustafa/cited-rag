package io.github.seadmustafa.citedrag.retrieval;

import java.util.List;
import java.util.UUID;

/**
 * Every step of one search, so that a person can see why a passage was found. Best first.
 *
 * @param found every passage that a step mentions
 * @param reranked empty when the re-ranker is off or failed. Then the merged order counts
 * @param kept what goes on to the answer
 * @param evidence how well the best passage fits the question, or null without a re-ranker. Too weak a sign to refuse by itself: see docs/08-evaluation.md
 */
public record Trace(List<Hit> meaning, List<Hit> words, List<Hit> merged, List<Hit> reranked, List<Found> kept, List<Found> found, Double evidence) {
  /** The scores of two steps cannot be compared with each other. */
  public record Hit(UUID passageId, int rank, double score) {}
  public record Found(UUID passageId, UUID documentId, String title, int version, int page, String heading, String text) {}
}
