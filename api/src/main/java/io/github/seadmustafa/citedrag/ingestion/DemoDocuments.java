package io.github.seadmustafa.citedrag.ingestion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Adds the files in demo/files at the first start. They take the same way as an upload. */
@Component
@ConditionalOnExpression("!'${cited-rag.ingestion.demo:}'.isEmpty()")
class DemoDocuments implements ApplicationRunner {
  private record Demo(String id, String org, String title, String owner, List<String> groups, List<String> files) {}

  private final IngestDatabase database;
  private final FileStore store;
  private final Path folder;

  DemoDocuments(IngestDatabase database, FileStore store, Settings settings) {
    this.database = database;
    this.store = store;
    this.folder = Path.of(settings.ingestion().demo());
  }

  @Override
  public void run(ApplicationArguments arguments) throws IOException {
    int added = 0;
    for (var demo : JsonMapper.shared().readValue(Files.readString(folder.resolve("documents.json")), Demo[].class))
      for (int i = 0; i < demo.files().size(); i++) if (add(demo, demo.files().get(i), i == 0)) added++;
    LoggerFactory.getLogger(DemoDocuments.class).info("{} demo files are waiting to be read", added);
  }

  private boolean add(Demo demo, String name, boolean first) throws IOException {
    var content = Files.readAllBytes(folder.resolve(name));
    var sha = Uploads.sha256(content);
    UUID org = id(demo.org()), owner = id(demo.owner()), document = id(demo.id());
    return database.as(org, owner, () -> {
      if (database.db.sql("select exists (select 1 from ingestion_job where document_id = ? and sha256 = ?)").params(document, sha).query(Boolean.class).single()) return false;
      var type = FileKind.recognise(name, content).mediaType;
      database.db.sql("""
        insert into ingestion_job (org_id, owner_id, document_id, new_document, title, file_name, media_type, sha256, storage_key, group_ids)
        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::uuid[])
        """).params(org, owner, document, first, demo.title(), name, type, sha, store.put(org, content, type), demo.groups().stream().map(DemoDocuments::id).toArray(UUID[]::new)).update();
      return true;
    });
  }

  /** The same as md5('ines')::uuid in the demo data. */
  private static UUID id(String name) {
    try {
      var hex = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest(name.getBytes(StandardCharsets.UTF_8)));
      return UUID.fromString(hex.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"));
    } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
}
