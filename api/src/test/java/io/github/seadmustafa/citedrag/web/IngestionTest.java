package io.github.seadmustafa.citedrag.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.seadmustafa.citedrag.Harbour;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;

/** Upload, versions and deletion through the API, with real files, a real store and the real embedding model. */
class IngestionTest extends Harbour {
  static byte[] demo(String name) { try { return Files.readAllBytes(Path.of("..", "demo", name)); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); } }

  RestTestClient.ResponseSpec upload(String who, String name, byte[] content, Object documentId, String... groups) {
    var form = new LinkedMultiValueMap<String, Object>();
    form.add("file", new ByteArrayResource(content) { @Override public String getFilename() { return name; } });
    if (documentId != null) form.add("documentId", documentId.toString());
    for (var g : groups) form.add("groupIds", id(g).toString());
    return call(token(who), HttpMethod.POST, "/api/documents", form);
  }
  Map<String, Object> body(RestTestClient.ResponseSpec response) {
    var map = response.expectBody(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {}).returnResult().getResponseBody();
    return map == null ? new HashMap<>() : map;
  }
  Map<String, Object> finished(String who, Map<String, Object> job) throws InterruptedException {
    for (var end = Instant.now().plus(Duration.ofSeconds(40)); Instant.now().isBefore(end); Thread.sleep(100)) {
      var now = body(get(who, "/api/jobs/" + job.get("id")).expectStatus().isOk());
      if (List.of("ready", "failed").contains(now.get("status"))) return now;
    }
    throw new AssertionError("The job did not end");
  }
  /** Adds a file and waits for it. Gives the id of the document. */
  String add(String who, String file, Object documentId, String... groups) throws InterruptedException {
    var job = body(upload(who, file, demo("files/" + file), documentId, groups).expectStatus().isAccepted());
    assertThat(finished(who, job)).containsEntry("status", "ready");
    return (String) job.get("documentId");
  }
  @SuppressWarnings("unchecked")
  List<Map<String, Object>> passages(String who, String document, String page) { return (List<Map<String, Object>>) body(get(who, "/api/documents/" + document + "/pages/" + page).expectStatus().isOk()).get("passages"); }
  int count(String table) { return owner.sql("select count(*) from " + table).query(Integer.class).single(); }
  void noFilesLeft() throws InterruptedException {
    for (var end = Instant.now().plus(Duration.ofSeconds(10)); count("file_removal") > 0; Thread.sleep(100)) assertThat(Instant.now()).isBefore(end);
  }

  @Test
  void anUploadedPdfIsReadableForItsGroupsOnly() throws Exception {
    var id = add("ruth", "charter.pdf", null, "legal");
    var fuel = passages("ruth", id, "2").getFirst();
    assertThat(fuel).containsEntry("heading", "5. Fuel").containsEntry("suspicious", false);
    assertThat((String) fuel.get("text")).startsWith("The Charterer shall provide and pay for all fuel");
    assertThat((List<?>) fuel.get("boxes")).hasSizeGreaterThan(1);
    assertThat(titles("ruth")).contains("charter");
    for (var who : List.of("ines", "mira", "tomas", "anja", "sami")) {
      assertThat(titles(who)).doesNotContain("charter");
      for (var path : List.of("/pages/1", "/versions", "/file", "/impact")) get(who, "/api/documents/" + id + path).expectStatus().isNotFound();
      call(token(who), HttpMethod.DELETE, "/api/documents/" + id, null).expectStatus().isNotFound();
    }
    assertThat(list("jonas", "/api/audit?kind=document")).extracting(e -> e.get("actor") + ": " + e.get("text")).containsExactly("Ruth Amsel: Added “charter”");
  }

  @Test
  void theOriginalComesBackByteForByteAndAsADownload() throws Exception {
    var id = add("elin", "handbook.docx", null, "staff");
    var original = get("ines", "/api/documents/" + id + "/file").expectStatus().isOk().expectBody().returnResult();
    assertThat(original.getResponseBody()).isEqualTo(demo("files/handbook.docx"));
    assertThat(original.getResponseHeaders().getFirst("Content-Disposition")).startsWith("attachment");
    var copy = get("ines", "/api/documents/" + id + "/file?readingCopy=true").expectStatus().isOk().expectBody().returnResult();
    assertThat(new String(copy.getResponseBody(), 0, 5)).isEqualTo("%PDF-");
  }

  @Test
  void aNewVersionGoesLiveAndTheOldOneStays() throws Exception {
    var id = add("tomas", "manual-v1.pdf", null, "crew");
    var old = passages("ines", id, "3").getFirst();
    assertThat((String) old.get("text")).contains("every 14 days");
    assertThat(add("tomas", "manual-v2.pdf", id)).isEqualTo(id);
    assertThat((String) passages("ines", id, "3").getFirst().get("text")).contains("every seven days");
    assertThat(passages("ines", id, "3?version=1").getFirst()).as("an old citation still finds its passage").isEqualTo(old);
    assertThat(list("ines", "/api/documents/" + id + "/versions")).extracting(v -> v.get("number")).containsExactly(2, 1);

    // The old version can still be read and compared, for as long as the document is open to this reader.
    var changes = list("ines", "/api/documents/" + id + "/changes?from=1");
    assertThat(changes).extracting(c -> c.get("kind")).contains("same", "changed");
    assertThat(list("ines", "/api/documents/" + id + "/changes?from=2")).extracting(c -> c.get("kind")).containsOnly("same");
    get("ines", "/api/documents/" + id + "/changes?from=3").expectStatus().isNotFound();
    get("ines", "/api/documents/" + id + "/changes").expectStatus().isBadRequest();
    get("leo", "/api/documents/" + id + "/changes?from=1").expectStatus().isNotFound();
    assertThat(get("ines", "/api/documents/" + id + "/file?version=1").expectStatus().isOk().expectBody().returnResult().getResponseBody()).isEqualTo(demo("files/manual-v1.pdf"));
    get("ines", "/api/documents/" + id + "/file?version=9").expectStatus().isNotFound();
    get("leo", "/api/documents/" + id + "/file?version=1").expectStatus().isNotFound();
    assertThat(owner.sql("select count(*) from document_grant where document_id = ?").param(UUID.fromString(id)).query(Integer.class).single()).isEqualTo(1);
    get("ines", "/api/documents/" + id + "/pages/3?version=3").expectStatus().isNotFound();
  }

  @Test
  void theSameFileIsNotReadTwice() throws Exception {
    add("tomas", "email.pdf", null, "crew");
    assertThat((String) body(upload("tomas", "again.pdf", demo("files/email.pdf"), null, "crew").expectStatus().isEqualTo(409)).get("detail")).contains("“email”");
    // Somebody else has no way to learn that it is here.
    upload("ruth", "email.pdf", demo("files/email.pdf"), null, "legal").expectStatus().isAccepted();
    allDone();
  }

  @Test
  void aFailedFileSaysWhyAndLeavesNothingBehind() throws Exception {
    int documents = count("document"), pages = count("page");
    var job = body(upload("tomas", "Safety certificate.pdf", demo("trial/scan.pdf"), null, "crew").expectStatus().isAccepted());
    assertThat(finished("tomas", job)).containsEntry("status", "failed").hasEntrySatisfying("reason", r -> assertThat((String) r).contains("text recognition"));
    assertThat(count("document")).isEqualTo(documents);
    assertThat(count("page")).isEqualTo(pages);
    get("ruth", "/api/jobs/" + job.get("id")).expectStatus().isNotFound();
    assertThat(list("mira", "/api/admin/documents")).anySatisfy(d -> assertThat(d).containsEntry("title", "Safety certificate").containsEntry("status", "failed"));
    var key = owner.sql("select storage_key from ingestion_job").query(String.class).single();
    noFilesLeft();
    assertThat(stored(key)).isFalse();
  }

  @Test
  void onlyOwnersAddAndOnlyTheOwnerReplacesOrDeletes() throws Exception {
    var pdf = demo("files/pay.pdf");
    for (var who : List.of("ines", "mira", "jonas", "sami")) upload(who, "pay.pdf", pdf, null, "staff").expectStatus().isForbidden();
    upload("tomas", "pay.pdf", pdf, null, "b-staff").expectStatus().isNotFound();
    upload("tomas", "pay.pdf", pdf, null).expectStatus().isBadRequest();
    upload("tomas", "pay.pdf", pdf, id("handbook")).expectStatus().isForbidden();
    upload("tomas", "pay.pdf", pdf, id("minutes")).expectStatus().isNotFound();
    upload("tomas", "pay.exe", pdf, null, "staff").expectStatus().isEqualTo(415);
    upload("tomas", "big.pdf", Arrays.copyOf(pdf, 20 * 1024 * 1024 + 1), null, "staff").expectStatus().isEqualTo(413);
    call(token("tomas"), HttpMethod.DELETE, "/api/documents/" + id("handbook"), null).expectStatus().isForbidden();
    get("tomas", "/api/documents/" + id("handbook") + "/impact").expectStatus().isForbidden();
    assertThat(count("ingestion_job")).isZero();
  }

  @Test
  void aDeletedDocumentIsNowhere() throws Exception {
    var id = add("tomas", "manual-v1.pdf", null, "crew");
    add("tomas", "manual-v2.pdf", id);
    // Ines and Tomas. Per is in the group too, but suspended.
    assertThat(body(get("tomas", "/api/documents/" + id + "/impact"))).containsEntry("people", 2).containsEntry("versions", 2);
    var keys = owner.sql("select storage_key from document_version where document_id = ?").param(UUID.fromString(id)).query(String.class).list();
    assertThat(keys).hasSize(2).allMatch(this::stored);
    assertThat(tablesWith("hydraulic locks")).containsExactly("passage");

    call(token("tomas"), HttpMethod.DELETE, "/api/documents/" + id, null).expectStatus().isNoContent();
    assertThat(tablesWith("hydraulic locks")).isEmpty();
    assertThat(tablesWith(id)).isEmpty();
    get("ines", "/api/documents/" + id + "/pages/1").expectStatus().isNotFound();
    noFilesLeft();
    assertThat(keys).noneMatch(this::stored);
    assertThat(list("jonas", "/api/audit?kind=document")).first().satisfies(e -> assertThat(e).containsEntry("text", "Deleted “manual-v1”"));
  }

  @Test
  void aPersonWhoLosesTheRoleMeanwhilePublishesNothing() throws Exception {
    // Written as if it had been uploaded before the role was taken.
    owner.sql("""
      insert into ingestion_job (id, org_id, owner_id, document_id, new_document, title, file_name, media_type, sha256, storage_key, group_ids, next_try_at)
      values (?, ?, ?, ?, true, 'x', 'x.md', 'text/markdown', 'x', ?, '{}', now())
      """).params(id("job"), id("halden"), id("ines"), id("new"), put("# Hello\n\nText.")).update();
    var status = "";
    for (int i = 0; i < 200 && !status.equals("failed"); i++, Thread.sleep(100)) status = owner.sql("select status from ingestion_job").query(String.class).single();
    assertThat(owner.sql("select reason from ingestion_job").query(String.class).single()).contains("can no longer add documents");
    assertThat(owner.sql("select count(*) from document where id = ?").param(id("new")).query(Integer.class).single()).isZero();
  }

  @Test
  void aSentenceIsClosestToTheQuestionItAnswers() throws Exception {
    var id = add("elin", "policy.pdf", null, "staff");
    add("tomas", "manual-v2.pdf", null, "crew");
    var near = owner.sql("select heading_path from passage order by embedding <=> ?::vector limit 1")
      .param(Arrays.toString(model.embed("query: How soon do people get their money back?"))).query(String.class).single();
    assertThat(near).endsWith("Time to pay");
    assertThat(owner.sql("select vector_norm(embedding) from passage where document_id = ? limit 1").param(UUID.fromString(id)).query(Double.class).single()).isCloseTo(1, org.assertj.core.data.Offset.offset(0.001));
  }

  // ---- looking behind the API

  @org.springframework.beans.factory.annotation.Autowired org.springframework.ai.embedding.EmbeddingModel model;

  void allDone() throws InterruptedException { while (owner.sql("select count(*) from ingestion_job where status in ('waiting', 'processing')").query(Integer.class).single() > 0) Thread.sleep(100); }

  /** Every table that has this text in any column. */
  List<String> tablesWith(String text) {
    var found = new ArrayList<String>();
    for (var table : owner.sql("select relname from pg_class where relnamespace = 'public'::regnamespace and relkind = 'r'").query(String.class).list())
      if (owner.sql("select exists (select 1 from " + table + " t where t::text ilike '%' || ? || '%')").param(text).query(Boolean.class).single()) found.add(table);
    return found;
  }
}
