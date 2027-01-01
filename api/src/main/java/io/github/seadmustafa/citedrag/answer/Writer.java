package io.github.seadmustafa.citedrag.answer;

import io.github.seadmustafa.citedrag.retrieval.Trace;
import java.util.List;
import java.util.SortedSet;
import java.util.function.Consumer;

/** The model, behind an interface. Another provider needs another implementation of this and nothing else. */
interface Writer {
  /** It does not answer, or not in time, or not to the end. What was written before this may be used. */
  final class Unavailable extends RuntimeException {
    Unavailable(String why, Throwable cause) { super(why, cause); }
  }

  /** @param passages places in the list the model was given, counted from 0. Empty when it cites nothing */
  record Piece(String text, SortedSet<Integer> passages) {}

  /** Counts while the call runs, so that a call that breaks off is paid for too. */
  final class Meter {
    long input, output;
    /** The request has left, so it may be paid for even if no number ever came back. */
    boolean sent;
  }

  String model();
  /** False without a key. */
  boolean ready();
  /** Changes when the prompt, the model or its settings change. */
  String fingerprint();
  /** Characters of everything fixed that is sent, and the longest reply in tokens. For reserving. */
  long overhead();
  long longestReply();

  void write(String question, List<Trace.Found> passages, Stop stop, Meter meter, Consumer<Piece> each);
  /** A short reply to short text. Never pass a passage or an answer here: what comes back decides what is searched. */
  String reply(String task, String text, Stop stop, Meter meter);
}
