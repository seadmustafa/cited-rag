package io.github.seadmustafa.citedrag.evaluation;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * One line of evaluation/research.json: a question that asks for several things.
 *
 * @param parts each thing it asks for, as a question of its own. That is what a good plan would search for
 */
record HardQuestion(String id, String set, String reader, String question, List<Part> parts) {
  /** @param expected the passages that hold the answer, as "document: heading". Empty when this reader cannot get one, so that research must show a gap */
  record Part(String question, List<String> expected, List<String> facts) {
    boolean answerable() { return !expected.isEmpty(); }
  }

  static List<HardQuestion> all() throws IOException { return List.of(JsonMapper.shared().readValue(Files.readString(Question.FOLDER.resolve("research.json")), HardQuestion[].class)); }
  boolean heldOut() { return set.equals("held-out"); }
  List<Part> answerable() { return parts.stream().filter(Part::answerable).toList(); }
}
