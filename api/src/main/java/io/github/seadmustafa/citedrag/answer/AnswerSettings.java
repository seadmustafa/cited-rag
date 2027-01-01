package io.github.seadmustafa.citedrag.answer;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param apiKey from the environment. Empty means that passages are quoted
 * @param effort how much the model thinks: low, medium, high, xhigh or max
 * @param maxTokens thinking and text together. Also what is reserved before each call
 * @param silence the longest wait for the next piece
 * @param quotes how many passages are quoted when the model cannot answer
 */
@ConfigurationProperties("cited-rag.answer")
record AnswerSettings(String apiKey, String url, String model, String effort, long maxTokens, Duration silence, Duration maxTime, int quotes) {
  /** So that no log can print the key. */
  @Override public String toString() { return "AnswerSettings[" + model + ", " + effort + "]"; }
}
