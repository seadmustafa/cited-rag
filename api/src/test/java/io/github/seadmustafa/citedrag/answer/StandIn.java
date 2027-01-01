package io.github.seadmustafa.citedrag.answer;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Speaks the streaming format of the Claude API and says what a test tells it to. It shows that our side is right.
 * It says nothing about how good real answers are: that is what AnswerQualityTest measures.
 */
final class StandIn {
  interface Reply { void to(HttpExchange exchange, Lines out) throws IOException, InterruptedException; }

  final List<JsonNode> requests = new CopyOnWriteArrayList<>();
  final List<String> broken = new CopyOnWriteArrayList<>();
  private final Queue<Reply> replies = new ArrayDeque<>();
  private final HttpServer server;

  StandIn() {
    try { server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0); } catch (IOException e) { throw new UncheckedIOException(e); }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/v1/messages", exchange -> {
      requests.add(JsonMapper.shared().readTree(exchange.getRequestBody().readAllBytes()));
      Reply reply;
      synchronized (replies) { reply = replies.poll(); }
      try (exchange) { (reply == null ? error(500, "api_error") : reply).to(exchange, new Lines(exchange)); }
      catch (IOException e) { broken.add(String.valueOf(e.getMessage())); }
      catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    });
    server.start();
  }

  String url() { return "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort(); }
  void next(Reply... more) { synchronized (replies) { replies.addAll(List.of(more)); } }
  void forget() { requests.clear(); broken.clear(); synchronized (replies) { replies.clear(); } }

  static Reply error(int status, String type) {
    return (exchange, _) -> {
      var body = JsonMapper.shared().writeValueAsBytes(Map.of("type", "error", "error", Map.of("type", type, "message", "told to")));
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(status, body.length);
      exchange.getResponseBody().write(body);
    };
  }

  /** A text, and the numbers of the documents it cites. */
  record Said(String text, int... cites) {}
  static Said said(String text, int... cites) { return new Said(text, cites); }

  static Reply says(Said... all) { return says("end_turn", all); }
  static Reply says(String stop, Said... all) {
    return (_, out) -> { out.start(1000); for (int i = 0; i < all.length; i++) out.block(i, all[i]); out.end(stop, 50); };
  }

  static final class Lines {
    private final HttpExchange exchange;
    Lines(HttpExchange exchange) { this.exchange = exchange; }

    void send(String type, Map<String, ?> data) throws IOException {
      var all = new java.util.LinkedHashMap<String, Object>(Map.of("type", type));
      all.putAll(data);
      exchange.getResponseBody().write(("event: " + type + "\ndata: " + JsonMapper.shared().writeValueAsString(all) + "\n\n").getBytes(StandardCharsets.UTF_8));
      exchange.getResponseBody().flush();
    }
    void start(int input) throws IOException {
      exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
      exchange.sendResponseHeaders(200, 0);
      var message = new java.util.LinkedHashMap<String, Object>(Map.of("id", "msg_1", "type", "message", "role", "assistant", "model", "claude-opus-5-6", "content", List.of(), "usage", Map.of("input_tokens", input, "output_tokens", 1)));
      message.put("stop_reason", null);
      message.put("stop_sequence", null);
      send("message_start", Map.of("message", message));
    }
    void block(int index, Said said) throws IOException {
      send("content_block_start", Map.of("index", index, "content_block", Map.of("type", "text", "text", "")));
      // In two parts, the way a real answer arrives.
      int half = said.text().length() / 2;
      for (var part : List.of(said.text().substring(0, half), said.text().substring(half))) send("content_block_delta", Map.of("index", index, "delta", Map.of("type", "text_delta", "text", part)));
      for (int document : said.cites()) send("content_block_delta", Map.of("index", index, "delta", Map.of("type", "citations_delta", "citation",
        Map.of("type", "content_block_location", "cited_text", "…", "document_index", document, "document_title", "…", "start_block_index", 0, "end_block_index", 1))));
      send("content_block_stop", Map.of("index", index));
    }
    void end(String reason, int output) throws IOException {
      var delta = new java.util.LinkedHashMap<String, Object>(Map.of("stop_reason", reason));
      delta.put("stop_sequence", null);
      send("message_delta", Map.of("delta", delta, "usage", Map.of("output_tokens", output)));
      send("message_stop", Map.of());
    }
  }
}
