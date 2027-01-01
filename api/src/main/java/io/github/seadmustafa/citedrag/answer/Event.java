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
  /** @param type meaning, words or merged */
  record Hits(String type, List<Trace.Hit> hits) implements Event {}
  record Reranked(List<Trace.Hit> hits, List<UUID> kept) implements Event { public String type() { return "reranked"; } }
  /** @param text plain text. It may repeat what a document says, so it is never HTML */
  record Claim(int position, String text, List<UUID> passageIds, Mode mode) implements Event { public String type() { return "claim"; } }
  record Refusal(List<UUID> nearest) implements Event { public String type() { return "refusal"; } }
  record Done(Outcome outcome, Because because, long tookMs) implements Event { public String type() { return "done"; } }
  record Failed(Problem problem) implements Event { public String type() { return "error"; } }
  record Problem(String title, int status, String detail) {}
}
