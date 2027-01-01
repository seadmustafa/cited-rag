package io.github.seadmustafa.citedrag.answer;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import io.github.seadmustafa.citedrag.retrieval.Trace;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** What a reader can follow while a question is answered, in this order. The contract is docs/api/openapi.yaml. */
public sealed interface Event {
  @JsonProperty("type") String type();

  enum Mode { WRITTEN, QUOTED; @JsonValue String code() { return name().toLowerCase(Locale.ROOT); } }
  enum Outcome { ANSWERED, QUOTED, REFUSED, STOPPED, FAILED; @JsonValue String code() { return name().toLowerCase(Locale.ROOT); } }
  /** Why passages are quoted instead of answered from. */
  enum Because { UNAVAILABLE, LIMIT; @JsonValue String code() { return name().toLowerCase(Locale.ROOT); } }

  /** @param readablePages the pages this reader can open. That others exist is never said */
  record Scope(UUID runId, int readablePages) implements Event { public String type() { return "scope"; } }
  record Rewritten(String question) implements Event { public String type() { return "rewritten"; } }
  /** Where the passages are that the next events mention. Each is sent once, before anything refers to it. */
  record Passages(List<Place> passages) implements Event { public String type() { return "passages"; } }
  record Place(UUID id, UUID documentId, String title, int version, int page, String heading) {}
  /** @param type meaning, words or merged */
  record Hits(String type, List<Trace.Hit> hits) implements Event {}
  record Reranked(List<Trace.Hit> hits, List<UUID> kept) implements Event { public String type() { return "reranked"; } }
  /** @param text plain text. It may repeat what a document says, so it is never HTML
   *  @param step the step of research that found it, or null */
  record Claim(int position, String text, List<UUID> passageIds, Mode mode, Integer step) implements Event { public String type() { return "claim"; } }
  /** The whole list each time. A planned step that ends with nothing is a gap in the answer. */
  record Steps(List<Step> steps) implements Event { public String type() { return "steps"; } }
  /** @param because why an earlier finding added this step, or null when it was planned */
  record Step(int id, String question, String because, State state) {}
  /** Quoted: there are passages, but no model has said whether they answer the question. */
  enum State { WAITING, SEARCHING, FOUND, QUOTED, NOTHING; @JsonValue public String code() { return name().toLowerCase(Locale.ROOT); } }
  record Refusal(List<UUID> nearest) implements Event { public String type() { return "refusal"; } }
  record Done(Outcome outcome, Because because, long tookMs) implements Event { public String type() { return "done"; } }
  record Failed(Problem problem) implements Event { public String type() { return "error"; } }
  record Problem(String title, int status, String detail) {}
}
