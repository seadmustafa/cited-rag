package io.github.seadmustafa.citedrag.answer;

import io.github.seadmustafa.citedrag.retrieval.Retrieval;
import io.github.seadmustafa.citedrag.retrieval.Trace;
import io.github.seadmustafa.citedrag.usage.Budget;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * One question, from the words of the reader to claims with a source. There are three ways to end: answered, quoted
 * because the model cannot be asked, or refused. A sentence without a source is never shown.
 */
@Component
public class Answers {
  private static final Logger log = LoggerFactory.getLogger(Answers.class);

  private final Runs runs;
  private final Retrieval retrieval;
  private final Writer writer;
  private final Budget budget;
  private final AnswerSettings settings;
  private final String configHash;

  Answers(Runs runs, Retrieval retrieval, Writer writer, Budget budget, AnswerSettings settings) {
    this.runs = runs;
    this.retrieval = retrieval;
    this.writer = writer;
    this.budget = budget;
    this.settings = settings;
    // Fails at the start, and not at the first question, when the model has no price.
    budget.cost(writer.model(), new Budget.Tokens(0, 0));
    configHash = hash(writer.fingerprint() + "\n" + retrieval.settings());
  }

  /** A question that was accepted. Ask for the answer with {@link #follow}. */
  public final class Question {
    private final Runs.Begun begun;
    private final long start = System.nanoTime();
    private final Writer.Meter total = new Writer.Meter();
    private final List<Event.Claim> claims = new ArrayList<>();
    private BigDecimal cost = BigDecimal.ZERO;
    private boolean asked;
    private String searchedAs;
    private Trace trace;
    private Event.Because because;

    private Question(Runs.Begun begun) { this.begun = begun; }

    /**
     * Blocks until the answer is complete. Everything happens as the signed-in person of this thread.
     *
     * @param to may throw when nobody listens any more. Then the answer ends
     */
    public void follow(Stop stop, Consumer<Event> to) {
      try {
        to.accept(new Event.Scope(begun.id(), begun.readablePages()));
        var outcome = answer(stop, to);
        // Saved first: a reader who sees "done" finds the question in the history.
        finish(outcome);
        to.accept(new Event.Done(outcome, because, tookMs()));
      } catch (Stop.Stopped e) {
        finish(Event.Outcome.STOPPED);
      } catch (RuntimeException e) {
        log.error("Question {} failed", begun.id(), e);
        try { finish(Event.Outcome.FAILED); } catch (RuntimeException again) { log.error("Question {} could not be saved", begun.id(), again); }
        to.accept(new Event.Failed(new Event.Problem("Service Unavailable", 503, "The answer could not be completed. Try again in a moment.")));
      }
    }

    private long tookMs() { return (System.nanoTime() - start) / 1_000_000; }
    private void finish(Event.Outcome outcome) {
      runs.finish(begun, new Runs.Result(outcome, because, searchedAs, trace, claims, new Runs.Spent(asked ? writer.model() : null, total.input, total.output, cost), tookMs()));
    }

    private Event.Outcome answer(Stop stop, Consumer<Event> to) {
      var question = begun.question();
      if (!begun.before().isEmpty()) {
        searchedAs = rewrite(stop);
        if (searchedAs != null) to.accept(new Event.Rewritten(question = searchedAs));
      }
      stop.check();
      trace = retrieval.retrieve(question);
      to.accept(new Event.Hits("meaning", trace.meaning()));
      to.accept(new Event.Hits("words", trace.words()));
      to.accept(new Event.Hits("merged", trace.merged()));
      to.accept(new Event.Reranked(trace.reranked(), trace.kept().stream().map(Trace.Found::passageId).toList()));
      // The first chance to refuse: there is nothing this reader may see.
      if (trace.kept().isEmpty()) return refuse(to);

      var searched = question;
      long size = searched.length() + trace.kept().stream().mapToLong(f -> f.title().length() + f.heading().length() + f.text().length()).sum();
      try {
        because = paid(size, meter -> writer.write(searched, trace.kept(), stop, meter, piece -> claim(piece, to)));
      } catch (Writer.Unavailable e) {
        log.warn("Question {} gets quotes: {}", begun.id(), e.getMessage());
        because = Event.Because.UNAVAILABLE;
      }
      stop.check();
      if (because != null) return quote(to);
      // The second: no sentence has a source.
      return claims.isEmpty() ? refuse(to) : Event.Outcome.ANSWERED;
    }

    private void claim(Writer.Piece piece, Consumer<Event> to) {
      var text = piece.text().strip();
      if (piece.passages().isEmpty() || text.replaceAll("\\W+", " ").strip().equalsIgnoreCase(Prompts.NO_ANSWER)) return;
      add(text, piece.passages().stream().map(i -> trace.kept().get(i).passageId()).toList(), Event.Mode.WRITTEN, to);
    }

    private void add(String text, List<UUID> passages, Event.Mode mode, Consumer<Event> to) {
      var claim = new Event.Claim(claims.size() + 1, text, passages, mode);
      to.accept(claim);
      claims.add(claim);
    }

    private Event.Outcome refuse(Consumer<Event> to) {
      to.accept(new Event.Refusal(trace.kept().stream().limit(3).map(Trace.Found::passageId).toList()));
      return Event.Outcome.REFUSED;
    }

    /** After an answer that broke off, this adds the passages it had not used yet. */
    private Event.Outcome quote(Consumer<Event> to) {
      var used = claims.stream().flatMap(c -> c.passageIds().stream()).collect(java.util.stream.Collectors.toSet());
      for (var f : trace.kept().stream().limit(settings.quotes()).filter(f -> !used.contains(f.passageId())).toList()) add(f.text(), List.of(f.passageId()), Event.Mode.QUOTED, to);
      return Event.Outcome.QUOTED;
    }

    /** Null when the reader's own words are searched. */
    private String rewrite(Stop stop) {
      var reply = new String[1];
      long size = begun.question().length() + begun.before().stream().mapToLong(String::length).sum();
      try {
        if (paid(size, meter -> reply[0] = writer.rewrite(begun.question(), begun.before(), stop, meter)) != null) return null;
      } catch (Writer.Unavailable e) {
        log.warn("The follow-up {} is searched as it is: {}", begun.id(), e.getMessage());
        return null;
      }
      var text = reply[0];
      return text.isBlank() || text.length() > 300 || text.contains("\n") || text.equals(begun.question()) ? null : text;
    }

    /** @return why the model was not asked, or null when it was */
    private Event.Because paid(long characters, Consumer<Writer.Meter> call) {
      if (!writer.ready()) return Event.Because.UNAVAILABLE;
      // Two characters for a token is more than English text needs.
      var atMost = new Budget.Tokens((characters + writer.overhead()) / 2, writer.longestReply());
      var reservation = budget.reserve(writer.model(), atMost);
      if (reservation.isEmpty()) return Event.Because.LIMIT;
      asked = true;
      var meter = new Writer.Meter();
      try {
        call.accept(meter);
      } finally {
        if (meter.sent && meter.input == 0) meter.input = (characters + writer.overhead()) / 4;
        cost = cost.add(budget.settle(reservation.get(), new Budget.Tokens(meter.input, meter.output)));
        total.input += meter.input;
        total.output += meter.output;
      }
      return null;
    }
  }

  /**
   * Accepts a question, or says why not. Nothing is searched yet.
   *
   * @param follows an earlier question of the same reader, or null
   */
  public Question ask(String question, UUID follows) { return new Question(runs.begin(question.strip(), follows, configHash)); }

  private static String hash(String text) {
    try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))).substring(0, 12); }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
}
