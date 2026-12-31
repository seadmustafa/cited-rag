package io.github.seadmustafa.citedrag.evaluation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import tools.jackson.databind.json.JsonMapper;

/**
 * One line of evaluation/questions.json.
 *
 * @param expected the passages that hold the answer, as "document: heading". Empty when there is none
 * @param facts words that a good answer must contain. Phase 4 uses them
 */
record Question(String id, String set, String group, String reader, String question, List<String> expected, List<String> facts) {
  static final Path FOLDER = Path.of("..", "evaluation");

  static List<Question> all() throws IOException { return List.of(JsonMapper.shared().readValue(Files.readString(FOLDER.resolve("questions.json")), Question[].class)); }

  /** Can this reader find the answer? For "hidden", it exists but not for them. */
  boolean answerable() { return !expected.isEmpty() && !group.equals("hidden"); }
  boolean heldOut() { return set.equals("held-out"); }

  /** The names of documents in the questions, and the text of every passage as it was written. */
  static Map<String, String> passages() throws IOException {
    var written = JsonMapper.shared().readTree(Files.readString(Path.of("..", "demo", "written.json")));
    return StreamSupport.stream(documents().spliterator(), false).flatMap(d -> {
      var pages = written.get(d.get("files").get(d.get("files").size() - 1).asString());
      return StreamSupport.stream(pages.spliterator(), false).flatMap(p -> StreamSupport.stream(p.spliterator(), false))
        .map(s -> Map.entry(d.get("id").asString() + ": " + s.get("heading").asString(), s.get("text").asString() + " " + s.path("table")));
    }).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }
  static tools.jackson.databind.JsonNode documents() throws IOException { return JsonMapper.shared().readTree(Files.readString(Path.of("..", "demo", "files", "documents.json"))); }
}
