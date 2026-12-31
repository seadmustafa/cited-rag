package io.github.seadmustafa.citedrag.retrieval;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param candidates how many passages each of the two searches may name
 * @param keep how many passages go on to the answer
 * @param meaningWeight what a place in the search by meaning counts
 * @param wordsWeight what a place in the search by words counts. A weight of 0 turns that search off
 * @param fusion how flat the merge is: with a high number, the first place is worth little more than the tenth
 */
@ConfigurationProperties("cited-rag.retrieval")
public record RetrievalSettings(int candidates, int keep, double meaningWeight, double wordsWeight, int fusion) {
  public RetrievalSettings weighing(double meaning, double words) { return new RetrievalSettings(candidates, keep, meaning, words, fusion); }
}
