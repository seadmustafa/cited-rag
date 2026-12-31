package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.ingestion.Layout.Box;
import io.github.seadmustafa.citedrag.ingestion.Layout.Heading;
import io.github.seadmustafa.citedrag.ingestion.Layout.Line;
import io.github.seadmustafa.citedrag.ingestion.Layout.Row;
import io.github.seadmustafa.citedrag.ingestion.Layout.Table;
import io.github.seadmustafa.citedrag.ingestion.Layout.Text;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToIntFunction;

/** The splitting rules of docs/05-rag-pipeline.md. */
final class Splitter {
  static final int ENOUGH = 80, AIM = 300, LIMIT = 450;

  /** {@code position} counts from 1 on each page. */
  record Passage(int page, int position, String headingPath, String body, boolean table, List<Box> boxes) {}

  private final ToIntFunction<String> tokens;
  private final List<Passage> passages = new ArrayList<>();
  /** The headings above the current text. Its size is not its level: levels can be skipped. */
  private final List<Heading> headings = new ArrayList<>();
  private final StringBuilder body = new StringBuilder();
  private final List<Box> boxes = new ArrayList<>();
  private int page, position;

  private Splitter(ToIntFunction<String> tokens) { this.tokens = tokens; }

  static List<Passage> split(Layout layout, ToIntFunction<String> tokens) {
    var splitter = new Splitter(tokens);
    for (var page : layout.pages()) splitter.read(page);
    return splitter.passages;
  }

  private void read(Layout.Page next) {
    page++;
    position = 0;
    for (var block : next.blocks()) {
      switch (block) {
        case Heading h -> {
          flush(false);
          headings.removeIf(above -> above.level() >= h.level());
          headings.add(h);
        }
        case Text t -> add(t);
        case Table t -> add(t);
      }
    }
    // A citation names one page, so nothing crosses it. The headings stay for the text that goes on.
    flush(false);
  }

  private void add(Text t) {
    if (tokens.applyAsInt(t.text()) > LIMIT) {
      flush(false);
      for (var part : sentences(t)) add(part);
      return;
    }
    if (!body.isEmpty()) {
      int now = tokens.applyAsInt(body.toString()), together = now + tokens.applyAsInt(t.text());
      if (together > LIMIT || together > AIM && now >= ENOUGH) flush(false);
    }
    if (!body.isEmpty()) body.append('\n');
    body.append(t.text());
    t.lines().forEach(l -> boxes.add(l.box()));
  }

  private void add(Table t) {
    var header = t.rows().getFirst();
    int size = tokens.applyAsInt(text(t.rows()));
    // A short text in front says what the table is about.
    if (tokens.applyAsInt(body.toString()) > ENOUGH || tokens.applyAsInt(body.toString()) + size > LIMIT) flush(false);
    if (size <= LIMIT) { put(t.rows()); return; }
    var part = new ArrayList<Row>(List.of(header));
    for (var row : t.rows().subList(1, t.rows().size())) {
      var with = new ArrayList<>(part);
      with.add(row);
      if (part.size() > 1 && tokens.applyAsInt(text(with)) > LIMIT) {
        put(part);
        part = new ArrayList<>(List.of(header));
      }
      part.add(row);
    }
    put(part);
  }
  private void put(List<Row> rows) {
    if (!body.isEmpty()) body.append('\n');
    body.append(text(rows));
    rows.forEach(r -> boxes.add(r.box()));
    flush(true);
  }
  private static String text(List<Row> rows) { return String.join("\n", rows.stream().map(Row::text).toList()); }

  private void flush(boolean table) {
    if (!body.isEmpty()) passages.add(new Passage(page, ++position, String.join(" › ", headings.stream().map(Heading::text).toList()), body.toString(), table, List.copyOf(boxes)));
    body.setLength(0);
    boxes.clear();
  }

  /** Whole sentences up to the aim. A sentence that is too long by itself is divided between words. */
  private List<Text> sentences(Text t) {
    var ends = new ArrayList<Integer>();
    var sentence = BreakIterator.getSentenceInstance(Locale.ENGLISH);
    sentence.setText(t.text());
    for (int start = sentence.first(), end = sentence.next(); end != BreakIterator.DONE; start = end, end = sentence.next()) {
      if (tokens.applyAsInt(t.text().substring(start, end)) > LIMIT) words(t.text(), start, end, ends);
      ends.add(end);
    }
    var parts = new ArrayList<Text>();
    int start = 0, last = 0;
    for (int end : ends) {
      if (last > start && tokens.applyAsInt(t.text().substring(start, end)) > AIM) {
        parts.add(part(t, start, last));
        start = last;
      }
      last = end;
    }
    parts.add(part(t, start, last));
    return parts;
  }
  /** Marks a place to divide about every 100 letters, or in the middle of a word that is longer. */
  private static void words(String text, int start, int end, List<Integer> ends) {
    for (int at = start + 100; at < end; at += 100) {
      int space = text.lastIndexOf(' ', at);
      ends.add(space > at - 100 ? space + 1 : at);
    }
  }
  private static Text part(Text t, int from, int to) {
    var lines = t.lines().stream().filter(l -> l.start() < to && l.end() > from).map(l -> new Line(Math.max(0, l.start() - from), Math.min(to, l.end()) - from, l.box())).toList();
    return new Text(t.text().substring(from, to).strip(), lines);
  }
}
