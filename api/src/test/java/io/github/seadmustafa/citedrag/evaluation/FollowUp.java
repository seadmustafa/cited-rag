package io.github.seadmustafa.citedrag.evaluation;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * One line of evaluation/follow-ups.json.
 *
 * @param before the question asked first
 * @param question the follow-up, in the reader's words
 * @param full the same, so that it can be understood alone. What a good rewrite would find
 */
record FollowUp(String id, String set, String reader, String before, String question, String full, List<String> expected, List<String> facts) {
  static List<FollowUp> all() throws IOException { return List.of(JsonMapper.shared().readValue(Files.readString(Question.FOLDER.resolve("follow-ups.json")), FollowUp[].class)); }
  /** What a program without a model could do. */
  String joined() { return before + " " + question; }
  Question asking(String words) { return new Question(id, set, "follow-up", reader, words, expected, facts); }
}
