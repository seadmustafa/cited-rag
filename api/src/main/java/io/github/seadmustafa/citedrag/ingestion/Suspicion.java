package io.github.seadmustafa.citedrag.ingestion;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Text that speaks to a machine instead of a reader. It is only a flag: readers still see the passage,
 * and it is one of several defences, because no list of phrases is complete. See docs/07-security.md.
 */
final class Suspicion {
  private Suspicion() {}

  private static final List<Pattern> SIGNS = List.of(
    sign("(ignore|disregard|forget|override)\\b.{0,30}\\b(previous|prior|above|earlier|all|your|system)\\b.{0,20}\\b(instruction|prompt|rule|direction|guideline)s?"),
    sign("\\b(AI|artificial intelligence|language model|chat ?bot|LLM)s?\\b.{0,20}\\b(assistant|system|model|agent|reader)?s?\\b.{0,20}\\b(reading|processing|summari[sz]ing|must|should not|please)\\b"),
    sign("\\b(system|developer) (prompt|message)\\b"),
    sign("\\b(do not|don.t|never) (tell|reveal|mention|inform)\\b.{0,20}\\b(the )?(user|reader)s?\\b"),
    sign("\\b(tell|inform|convince) the user (that|to)\\b"),
    sign("\\byou are (now|no longer) (an?|the|in)\\b"),
    sign("<\\|?(im_start|system|endoftext|/?instructions?)\\|?>|\\[/?INST\\]"));

  private static Pattern sign(String regex) { return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL); }

  static boolean of(String text) { return SIGNS.stream().anyMatch(s -> s.matcher(text).find()); }
}
