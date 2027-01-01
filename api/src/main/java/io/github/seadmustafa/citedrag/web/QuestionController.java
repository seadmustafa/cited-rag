package io.github.seadmustafa.citedrag.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.seadmustafa.citedrag.answer.Answers;
import io.github.seadmustafa.citedrag.answer.Event;
import io.github.seadmustafa.citedrag.answer.Stop;
import io.github.seadmustafa.citedrag.research.Research;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Questions, answered as a stream of events. */
@RestController
@RequestMapping("/api/questions")
class QuestionController {
  enum Mode { @JsonProperty("quick") QUICK, @JsonProperty("research") RESEARCH }
  record Ask(@NotBlank @Size(max = 300) String question, Mode mode, UUID follows) {}

  private static final long LONGEST_MS = 180_000, LONGEST_RESEARCH_MS = 420_000, HEARTBEAT_MS = 1_000;

  private final Answers answers;

  private final Research research;

  QuestionController(Answers answers, Research research) { this.answers = answers; this.research = research; }

  @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter ask(@Valid @RequestBody Ask ask) {
    // Still an ordinary request: whoever may not ask gets an ordinary error.
    boolean inSteps = ask.mode() == Mode.RESEARCH;
    var question = inSteps ? answers.ask(ask.question(), ask.follows(), research) : answers.ask(ask.question(), ask.follows());
    var stream = new SseEmitter(inSteps ? LONGEST_RESEARCH_MS : LONGEST_MS);
    var stop = new Stop();
    stream.onTimeout(stop::ask);
    stream.onError(_ -> stop.ask());
    Thread.ofVirtual().name("answer").start(new DelegatingSecurityContextRunnable(() -> {
      var heartbeat = Thread.ofVirtual().start(() -> beat(stream, stop));
      try {
        question.follow(stop, event -> send(stream, stop, SseEmitter.event().name(event.type()).data(event, MediaType.APPLICATION_JSON)));
      } finally {
        heartbeat.interrupt();
        stream.complete();
      }
    }));
    return stream;
  }

  /** A server notices a closed page only when it writes. So it writes a comment while the model thinks. */
  private static void beat(SseEmitter stream, Stop stop) {
    try {
      while (true) { Thread.sleep(HEARTBEAT_MS); stream.send(SseEmitter.event().comment("")); }
    } catch (InterruptedException _) {
    } catch (IOException | IllegalStateException _) { stop.ask(); }
  }

  private static void send(SseEmitter stream, Stop stop, SseEmitter.SseEventBuilder event) {
    try { stream.send(event); } catch (IOException | IllegalStateException _) { stop.ask(); }
  }
}
