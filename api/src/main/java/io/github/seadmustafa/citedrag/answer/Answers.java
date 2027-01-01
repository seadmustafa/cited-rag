package io.github.seadmustafa.citedrag.answer;

import io.github.seadmustafa.citedrag.retrieval.Retrieval;
import io.github.seadmustafa.citedrag.retrieval.Trace;
import io.github.seadmustafa.citedrag.usage.Budget;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * One question, from the words of the reader to claims with a source. There are three ways to end: answered, quoted
 * because the model cannot be asked, or refused. A sentence without a source is never shown.
 *
 * <p>How a question is answered is a {@link Course}. The ordinary one is a single search. Everything that must hold
 * for every answer is here and not in the course: sources, permissions, cost, stopping and what is stored.
 */
@Component
public class Answers {
  private static final Logger log = LoggerFactory.getLogger(Answers.class);

  private final Runs runs;
  private final Retrieval retrieval;
  private final Writer writer;
  private final Budget budget;
  private final AnswerSettings settings;

  Answers(Runs runs, Retrieval retrieval, Writer writer, Budget budget, AnswerSettings settings) {
    this.runs = runs;
    this.retrieval = retrieval;
    this.writer = writer;
    this.budget = budget;
    this.settings = settings;
    // Fails at the start, and not at the first question, when the model has no price.
    budget.cost(writer.model(), new Budget.Tokens(0, 0));
  }

  /** A way to come to an answer. */
  public interface Course {
    String mode();
    /** Changes when its prompts or limits change. */
    String fingerprint();
    void take(Run run);
  }

  /** What a course can do with one question. Each method ends the answer when the reader has left. */
  public interface Run {
    /** As it is searched for. A follow-up is complete by now. */
    String question();
    /** @param step the step of research, or null */
    Trace search(String question, Integer step);
    /**
     * Shows what these passages answer. When the model cannot be asked, it shows the passages themselves.
     *
     * @param passages all of them must come from {@link Retrieval}, as this reader
     */
    Written write(String question, List<Trace.Found> passages, Integer step);
    /** What the model replies to a short text, or nothing. The text must not come from a document. */
    Optional<String> reply(String task, String text);
    void show(Event.Steps steps);
  }
  /** @param claims what was found, including what the reader has seen before */
  public record Written(List<Event.Claim> claims, boolean quoted) {}

  private static final Course ONE_SEARCH = new Course() {
    public String mode() { return "quick"; }
    public String fingerprint() { return ""; }
    public void take(Run run) { run.write(run.question(), run.search(run.question(), null).kept(), null); }
  };

  /** A question that was accepted. Ask for the answer with {@link #follow}. */
  public final class Question {
    private final Runs.Begun begun;
    private final Course course;
    private final long start = System.nanoTime();
    private final Writer.Meter total = new Writer.Meter();
    private final List<Event.Claim> claims = new ArrayList<>();
    private final List<Runs.Searched> searches = new ArrayList<>();
    private final Map<UUID, Trace.Found> given = new HashMap<>();
    private final Set<UUID> placed = new HashSet<>();
    private List<Event.Step> steps = List.of();
    private BigDecimal cost = BigDecimal.ZERO;
    private boolean asked;
    private String searchedAs;
    private Event.Because because;

    private Question(Runs.Begun begun, Course course) { this.begun = begun; this.course = course; }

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
      runs.finish(begun, new Runs.Result(outcome, because, searchedAs, searches, given, steps, claims, new Runs.Spent(asked ? writer.model() : null, total.input, total.output, cost), tookMs()));
    }

    private Event.Outcome answer(Stop stop, Consumer<Event> to) {
      // The first chance to refuse: there is nothing this reader may see.
      if (begun.readablePages() > 0) {
        if (!begun.before().isEmpty() && (searchedAs = rewrite(stop)) != null) to.accept(new Event.Rewritten(searchedAs));
        course.take(new Answering(stop, to));
        stop.check();
      }
      if (claims.isEmpty()) {
        to.accept(new Event.Refusal(nearest()));
        return Event.Outcome.REFUSED;
      }
      return because == null ? Event.Outcome.ANSWERED : Event.Outcome.QUOTED;
    }

    /** The best passage of each search, then the second of each, and so on. */
    private List<UUID> nearest() {
      return IntStream.range(0, 3).boxed().flatMap(i -> searches.stream().map(s -> s.trace().kept()).filter(k -> k.size() > i).map(k -> k.get(i).passageId())).distinct().limit(3).toList();
    }

    private void places(List<Trace.Found> found, Consumer<Event> to) {
      var fresh = found.stream().filter(f -> placed.add(f.passageId())).map(f -> new Event.Place(f.passageId(), f.documentId(), f.title(), f.version(), f.page(), f.heading().substring(f.heading().lastIndexOf('›') + 1).strip())).toList();
      if (!fresh.isEmpty()) to.accept(new Event.Passages(fresh));
    }

    private final class Answering implements Run {
      private final Stop stop;
      private final Consumer<Event> to;
      private Answering(Stop stop, Consumer<Event> to) { this.stop = stop; this.to = to; }

      @Override public String question() { return searchedAs == null ? begun.question() : searchedAs; }

      @Override public Trace search(String question, Integer step) {
        stop.check();
        var trace = retrieval.retrieve(question);
        searches.add(new Runs.Searched(step == null ? 0 : step, trace));
        places(trace.found(), to);
        to.accept(new Event.Hits("meaning", trace.meaning()));
        to.accept(new Event.Hits("words", trace.words()));
        to.accept(new Event.Hits("merged", trace.merged()));
        to.accept(new Event.Reranked(trace.reranked(), trace.kept().stream().map(Trace.Found::passageId).toList()));
        return trace;
      }

      @Override public Written write(String question, List<Trace.Found> passages, Integer step) {
        stop.check();
        var found = new ArrayList<Event.Claim>();
        if (passages.isEmpty()) return new Written(found, false);
        passages.forEach(p -> given.put(p.passageId(), p));
        places(passages, to);
        long size = question.length() + passages.stream().mapToLong(f -> f.title().length() + f.heading().length() + f.text().length()).sum();
        // Once the model has failed, the other steps do not wait for it again.
        if (because == null) try {
          because = paid(size, meter -> writer.write(question, passages, stop, meter, piece -> claim(piece, passages, step, found)));
        } catch (Writer.Unavailable e) {
          log.warn("Question {} gets quotes: {}", begun.id(), e.getMessage());
          because = Event.Because.UNAVAILABLE;
        }
        stop.check();
        if (because != null) quote(passages, step, found);
        return new Written(List.copyOf(found), because != null);
      }

      @Override public Optional<String> reply(String task, String text) { return Optional.ofNullable(Question.this.reply(task, text, stop)); }

      @Override public void show(Event.Steps now) {
        steps = now.steps();
        to.accept(now);
      }

      /** The second chance to refuse: a sentence without a source is dropped. */
      private void claim(Writer.Piece piece, List<Trace.Found> passages, Integer step, List<Event.Claim> found) {
        var text = piece.text().strip();
        if (piece.passages().isEmpty() || text.replaceAll("\\W+", " ").strip().equalsIgnoreCase(Prompts.NO_ANSWER)) return;
        found.add(add(text, piece.passages().stream().map(i -> passages.get(i).passageId()).toList(), Event.Mode.WRITTEN, step));
      }

      /** Leaves out the passages that were used before. */
      private void quote(List<Trace.Found> passages, Integer step, List<Event.Claim> found) {
        var used = claims.stream().flatMap(c -> c.passageIds().stream()).collect(Collectors.toSet());
        for (var f : passages.stream().limit(settings.quotes()).filter(f -> !used.contains(f.passageId())).toList()) found.add(add(f.text(), List.of(f.passageId()), Event.Mode.QUOTED, step));
      }

      /** Two steps may find the same. The reader sees it once. */
      private Event.Claim add(String text, List<UUID> passages, Event.Mode mode, Integer step) {
        var same = claims.stream().filter(c -> c.text().equalsIgnoreCase(text)).findFirst();
        if (same.isPresent()) return same.get();
        var claim = new Event.Claim(claims.size() + 1, text, passages, mode, step);
        to.accept(claim);
        claims.add(claim);
        return claim;
      }
    }

    /** Null when the reader's own words are searched. */
    private String rewrite(Stop stop) {
      var text = reply(Prompts.REWRITE, Prompts.toRewrite(begun.question(), begun.before()), stop);
      return text == null || text.isBlank() || text.length() > 300 || text.contains("\n") || text.equals(begun.question()) ? null : text;
    }

    private String reply(String task, String text, Stop stop) {
      var reply = new String[1];
      try {
        return paid(task.length() + text.length(), meter -> reply[0] = writer.reply(task, text, stop, meter)) == null ? reply[0] : null;
      } catch (Writer.Unavailable e) {
        log.warn("Question {} goes on without a reply: {}", begun.id(), e.getMessage());
        return null;
      }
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
  public Question ask(String question, UUID follows) { return ask(question, follows, ONE_SEARCH); }
  public Question ask(String question, UUID follows, Course course) {
    return new Question(runs.begin(question.strip(), follows, course.mode(), hash(writer.fingerprint() + "\n" + retrieval.settings() + "\n" + course.fingerprint())), course);
  }

  private static String hash(String text) {
    try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))).substring(0, 12); }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
}
