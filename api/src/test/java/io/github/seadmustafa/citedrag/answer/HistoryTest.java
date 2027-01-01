package io.github.seadmustafa.citedrag.answer;

import static io.github.seadmustafa.citedrag.answer.StandIn.said;
import static io.github.seadmustafa.citedrag.answer.StandIn.says;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** A reader's own questions: to find, to mark as wrong and to delete. */
class HistoryTest extends Asking {
  private static final String CHARTER = "Charter Agreement, MV Skarven";

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> pages(Map<String, Object> asked) { return (List<Map<String, Object>>) asked.get("pages"); }
  private List<Map<String, Object>> history(String who) { return list(who, "/api/questions"); }

  @Test
  void aQuestionStaysTiedToItsPages() {
    CLAUDE.next(says(said("Every seven days.", 0), said(" One zone at a time.", 0)));
    var first = ask("ines", SPRINKLERS).run();
    CLAUDE.next(says(said("How often is the fire pump tested?")));
    CLAUDE.next(says(said("NO ANSWER")));
    ask("ines", "And the pump?", first);

    var history = history("ines");
    assertThat(history).extracting(a -> a.get("question")).containsExactly("And the pump?", SPRINKLERS);
    assertThat(history.getFirst()).containsEntry("searchedAs", "How often is the fire pump tested?").containsEntry("follows", first.toString()).containsEntry("outcome", "refused").containsEntry("pages", List.of());
    assertThat(history.get(1)).containsEntry("id", first.toString()).containsEntry("outcome", "answered").containsEntry("markedWrong", false);
    // Two sentences from one page are one page.
    assertThat(pages(history.get(1))).singleElement().satisfies(p -> assertThat(p).containsEntry("title", "MV Skarven Technical Manual").containsEntry("version", 2).containsEntry("state", "current").containsKeys("documentId", "page"));
    assertThat(list("ines", "/api/questions?limit=1")).hasSize(1);
    assertThat(list("ines", "/api/questions?before=" + history.getFirst().get("askedAt"))).extracting(a -> a.get("question")).containsExactly(SPRINKLERS);
    get("ines", "/api/questions?limit=101").expectStatus().isBadRequest();
    for (var other : List.of("mira", "jonas", "tomas", "leo")) assertThat(history(other)).isEmpty();
  }

  /** T7 in docs/07-security.md. */
  @Test
  void theHistoryShowsNoPageThatHasBeenClosed() {
    CLAUDE.next(says(said("English law.", 0)));
    ask("ruth", "Which law governs the charter?");
    assertThat(pages(history("ruth").getFirst())).singleElement().satisfies(p -> assertThat(p).containsEntry("title", CHARTER).containsEntry("state", "current"));
    var charter = owner.sql("select id from document where title = ?").param(CHARTER).query(UUID.class).single();
    var grants = owner.sql("select group_id from document_grant where document_id = ?").param(charter).query(UUID.class).list();
    var documentOwner = owner.sql("select owner_id from document where id = ?").param(charter).query(UUID.class).single();
    try {
      owner.sql("delete from document_grant where document_id = ?").param(charter).update();
      owner.sql("update document set owner_id = ? where id = ?").params(id("tomas"), charter).update();
      assertThat(pages(history("ruth").getFirst())).singleElement().satisfies(p -> assertThat(p).containsEntry("state", "closed").doesNotContainKey("documentId"));
    } finally {
      owner.sql("update document set owner_id = ? where id = ?").params(documentOwner, charter).update();
      for (var g : grants) owner.sql("insert into document_grant (document_id, group_id, org_id) values (?, ?, ?)").params(charter, g, id("halden")).update();
    }
  }

  @Test
  void onlyTheReaderCanMarkAnAnswerAsWrong() {
    CLAUDE.next(says(said("Every ninety days.", 0)));
    var run = ask("ines", SPRINKLERS).run();
    var path = "/api/questions/" + run + "/feedback";
    for (var other : List.of("mira", "jonas", "leo", "sami")) call(token(other), HttpMethod.POST, path, null).expectStatus().isNotFound();
    assertThat(history("ines").getFirst()).containsEntry("markedWrong", false);
    for (int i = 0; i < 2; i++) call(token("ines"), HttpMethod.POST, path, null).expectStatus().isNoContent();
    assertThat(history("ines").getFirst()).containsEntry("markedWrong", true);
  }

  @Test
  void aDeletedQuestionIsGoneFromTheLogToo() {
    CLAUDE.next(says(said("Every seven days.", 0)));
    var run = ask("ines", SPRINKLERS).run();
    CLAUDE.next(says(said("Call the duty desk.", 0)));
    ask("ines", "Who do I call when I am ill?", run);
    var path = "/api/questions/" + run;
    for (var other : List.of("mira", "jonas", "leo", "sami")) call(token(other), HttpMethod.DELETE, path, null).expectStatus().isNotFound();
    call(token("ines"), HttpMethod.DELETE, path, null).expectStatus().isNoContent();
    call(token("ines"), HttpMethod.DELETE, path, null).expectStatus().isNotFound();

    assertThat(history("ines")).singleElement().satisfies(a -> assertThat(a).containsEntry("question", "Who do I call when I am ill?").doesNotContainKey("follows"));
    assertThat(count("select count(*) from claim where run_id = ?", run) + count("select count(*) from run_hit where run_id = ?", run)).isZero();
    var log = list("jonas", "/api/audit?kind=question");
    assertThat(log).hasSize(2);
    assertThat(log.getFirst()).containsEntry("text", "Who do I call when I am ill?");
    assertThat(log.get(1)).doesNotContainKey("text").containsEntry("actor", "Ines Dahl").containsEntry("result", "answered");
    assertThat(log.get(1).get("sources").toString()).contains("MV Skarven Technical Manual, version 2");
  }
}
