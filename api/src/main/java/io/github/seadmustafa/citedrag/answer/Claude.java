package io.github.seadmustafa.citedrag.answer;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.Timeout;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.CitationsConfigParam;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.ContentBlockSource;
import com.anthropic.models.messages.ContentBlockSourceContent;
import com.anthropic.models.messages.DocumentBlockParam;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import io.github.seadmustafa.citedrag.retrieval.Trace;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Claude, with citations turned on. Each passage is a document with one block, so a citation is a number that the API has checked:
 * the model never writes an id. Nothing here knows who is asking.
 */
@Component
@EnableConfigurationProperties(AnswerSettings.class)
class Claude implements Writer {
  private static final Logger log = LoggerFactory.getLogger(Claude.class);

  private final AnswerSettings settings;
  /** Null without a key. */
  private final AnthropicClient client;

  Claude(AnswerSettings settings) {
    this.settings = settings;
    client = settings.apiKey().isBlank() ? null : AnthropicOkHttpClient.builder().apiKey(settings.apiKey()).baseUrl(settings.url()).maxRetries(1)
      .timeout(Timeout.builder().connect(java.time.Duration.ofSeconds(5)).read(settings.silence()).request(settings.maxTime()).build()).build();
    if (client == null) log.warn("ANTHROPIC_API_KEY is not set. Questions are answered with quoted passages.");
  }

  @Override public String model() { return settings.model(); }
  @Override public boolean ready() { return client != null; }
  @Override public String fingerprint() { return String.join("\n", settings.model(), settings.effort(), String.valueOf(settings.maxTokens()), Prompts.ANSWER, Prompts.REWRITE); }
  /** The API adds a few hundred tokens of its own when citations are on. */
  @Override public long overhead() { return Prompts.ANSWER.length() + 2_000L; }
  @Override public long longestReply() { return settings.maxTokens(); }

  @Override
  public void write(String question, List<Trace.Found> passages, Stop stop, Meter meter, Consumer<Piece> each) {
    var content = new ArrayList<ContentBlockParam>();
    for (var passage : passages) content.add(ContentBlockParam.ofDocument(DocumentBlockParam.builder()
      .title(passage.title() + (passage.heading().isBlank() ? "" : " › " + passage.heading()))
      .source(ContentBlockSource.builder().contentOfBlockSource(List.of(ContentBlockSourceContent.ofText(TextBlockParam.builder().text(passage.text()).build()))).build())
      .citations(CitationsConfigParam.builder().enabled(true).build()).build()));
    content.add(ContentBlockParam.ofText(TextBlockParam.builder().text("Question: " + question).build()));
    stream(Prompts.ANSWER, content, stop, meter, passages.size(), each);
  }

  @Override
  public String rewrite(String question, List<String> before, Stop stop, Meter meter) {
    var text = new StringBuilder("Earlier questions:\n");
    before.forEach(b -> text.append("- ").append(oneLine(b)).append('\n'));
    text.append("\nNew question:\n").append(oneLine(question));
    var reply = new StringBuilder();
    stream(Prompts.REWRITE, List.of(ContentBlockParam.ofText(TextBlockParam.builder().text(text.toString()).build())), stop, meter, 0, p -> reply.append(p.text()));
    return reply.toString().strip();
  }

  private static String oneLine(String text) { return text.replaceAll("\\s+", " ").strip(); }

  private void stream(String system, List<ContentBlockParam> content, Stop stop, Meter meter, int documents, Consumer<Piece> each) {
    if (client == null) throw new Unavailable("There is no key", null);
    var params = MessageCreateParams.builder().model(settings.model()).maxTokens(settings.maxTokens())
      .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.of(settings.effort())).build())
      .system(system).addUserMessageOfContentBlockParams(content).build();
    stop.whileWaiting(() -> {
      var reading = new Reading(meter, documents, each);
      meter.sent = true;
      try (var response = client.messages().createStreaming(params)) {
        for (var events = response.stream().iterator(); events.hasNext(); ) reading.take(events.next());
      } catch (AnthropicServiceException e) {
        // An error is free. One in the middle of an answer is not, and that has been counted.
        meter.sent = false;
        // 400 and 401 are our mistakes and need somebody to look. The others pass.
        if (e.statusCode() < 500 && e.statusCode() != 429) log.error("Claude refuses our requests", e);
        throw new Unavailable("Claude answered with " + e.statusCode(), e);
      } catch (AnthropicException e) {
        throw new Unavailable("Claude does not answer", e);
      }
      reading.end();
      return null;
    });
  }

  /** One block of text is one piece. It is passed on when the next event shows that it was not cut off. */
  private static final class Reading {
    private final Meter meter;
    private final int documents;
    private final Consumer<Piece> each;
    private final StringBuilder text = new StringBuilder();
    private TreeSet<Integer> cited = new TreeSet<>();
    private StopReason reason;
    private long seen;

    Reading(Meter meter, int documents, Consumer<Piece> each) {
      this.meter = meter;
      this.documents = documents;
      this.each = each;
    }

    void take(RawMessageStreamEvent event) {
      event.messageStart().ifPresent(e -> {
        var usage = e.message().usage();
        meter.input = usage.inputTokens() + usage.cacheReadInputTokens().orElse(0L) + usage.cacheCreationInputTokens().orElse(0L);
        meter.output = usage.outputTokens();
      });
      if (event.isContentBlockStart()) pass();
      event.contentBlockDelta().ifPresent(e -> {
        e.delta().text().ifPresent(t -> {
          text.append(t.text());
          // The true number comes at the end. Until then, three characters count as a token.
          meter.output = Math.max(meter.output, (seen += t.text().length()) / 3);
        });
        e.delta().citations().flatMap(c -> c.citation().contentBlockLocation()).ifPresent(c -> {
          if (c.documentIndex() >= 0 && c.documentIndex() < documents) cited.add((int) c.documentIndex());
          else log.error("A citation points to document {} of {}", c.documentIndex(), documents);
        });
      });
      event.messageDelta().ifPresent(e -> {
        meter.output = e.usage().outputTokens();
        reason = e.delta().stopReason().orElse(null);
      });
    }

    private void pass() {
      if (!text.toString().isBlank()) each.accept(new Piece(text.toString(), cited));
      text.setLength(0);
      cited = new TreeSet<>();
    }

    void end() {
      // Cut off, refused or broken off: the last block may say half of something.
      if (!StopReason.END_TURN.equals(reason)) throw new Unavailable("The answer ended early: " + reason, null);
      pass();
    }
  }
}
