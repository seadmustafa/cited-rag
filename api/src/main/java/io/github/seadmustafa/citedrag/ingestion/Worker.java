package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.models.LocalEmbedding;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Turns waiting files into documents, one at a time. The list is a table, so nothing is lost when
 * the server stops, and a second server can help. Everything of a document is written in one transaction.
 */
@Component
class Worker {
  private static final Logger log = LoggerFactory.getLogger(Worker.class);
  private static final int TRIES = 3;

  private final IngestDatabase database;
  private final FileStore files;
  private final LocalEmbedding model;
  private final Settings.Ingestion settings;
  /** Parsing happens on a thread of its own, so that a file that never ends can be left behind. */
  private final ExecutorService parsing = Executors.newCachedThreadPool(Thread.ofPlatform().daemon().name("parse-", 1).factory());

  Worker(IngestDatabase database, FileStore files, LocalEmbedding model, Settings settings) {
    this.database = database;
    this.files = files;
    this.model = model;
    this.settings = settings.ingestion();
  }

  @Scheduled(fixedDelay = 500)
  void work() {
    for (var job = next(); job.isPresent(); job = next()) process(job.get());
  }

  /** Also takes over a job whose server stopped in the middle. Versions of one document keep their order. */
  private Optional<Job> next() {
    return database.inTransaction(() -> database.db.sql("""
      update ingestion_job set status = 'processing', started_at = now(), attempts = attempts + 1
      where id = (
        select j.id from ingestion_job j
        where (j.status = 'waiting' and j.next_try_at <= now() or j.status = 'processing' and j.started_at < now() - interval '15 minutes')
          and not exists (select 1 from ingestion_job e where e.document_id = j.document_id and e.status in ('waiting', 'processing') and (e.created_at, e.id) < (j.created_at, j.id))
        order by j.created_at limit 1 for update skip locked)
      returning id, org_id, owner_id, document_id, new_document, title, file_name, media_type, sha256, storage_key, group_ids, attempts
      """).query((r, _) -> new Job(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getObject(3, UUID.class), r.getObject(4, UUID.class), r.getBoolean(5),
        r.getString(6), r.getString(7), r.getString(8), r.getString(9), r.getString(10), (UUID[]) r.getArray(11).getArray(), r.getInt(12))).optional());
  }

  private void process(Job job) {
    String readingKey = null;
    try {
      if (job.attempts() > TRIES) throw new Unreadable("The file could not be processed.");
      var layout = parse(FileKind.of(job.mediaType()), files.get(job.storageKey()));
      var passages = Splitter.split(layout, model::tokens);
      if (passages.isEmpty()) throw new Unreadable("There is no text in this file.");
      var vectors = model.passages(passages.stream().map(p -> p.headingPath() + "\n" + p.body()).toList());
      if (layout.readingCopy() != null) readingKey = files.put(job.orgId(), layout.readingCopy(), FileKind.PDF.mediaType);
      var key = readingKey;
      database.as(job.orgId(), job.ownerId(), () -> { store(job, layout, passages, vectors, key); return null; });
      log.info("Job {} is ready: {} pages, {} passages", job.id(), layout.pages().size(), passages.size());
    } catch (Unreadable e) {
      fail(job, readingKey, e.getMessage());
    } catch (RuntimeException e) {
      log.error("Job {} failed, attempt {}", job.id(), job.attempts(), e);
      if (job.attempts() >= TRIES) fail(job, readingKey, "Something went wrong on our side. Add the file again later.");
      else retry(job, readingKey);
    }
  }

  private Layout parse(FileKind kind, byte[] content) {
    var result = parsing.submit(() -> Parsers.read(kind, content, settings.maxPages()));
    try {
      return result.get(settings.maxTime().toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      result.cancel(true);
      throw new Unreadable("Reading the file took too long.", e);
    } catch (ExecutionException e) {
      if (e.getCause() instanceof Unreadable reason) throw reason;
      // The content did this, also when it is a stack that grew too deep. Trying again would not help.
      log.warn("A parser failed", e.getCause());
      throw new Unreadable("The file is damaged.", e.getCause());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private void store(Job job, Layout layout, List<Splitter.Passage> passages, List<float[]> vectors, String readingKey) {
    var db = database.db;
    // Minutes may have passed since the upload.
    if (!db.sql("select app_has_role('owner')").query(Boolean.class).single()) throw new Unreadable("The person who added this file can no longer add documents.");
    db.sql("select pg_advisory_xact_lock(hashtextextended(?, 0))").param(job.documentId().toString()).query().singleRow();
    if (job.newDocument()) {
      db.sql("insert into document (id, org_id, owner_id, title) values (?, ?, ?, ?)").params(job.documentId(), job.orgId(), job.ownerId(), job.title()).update();
      db.sql("insert into document_grant (org_id, document_id, group_id) select org_id, ?, id from reader_group where id = any (?::uuid[])").params(job.documentId(), job.groupIds()).update();
    } else if (!db.sql("select exists (select 1 from document where id = ? and owner_id = ?)").params(job.documentId(), job.ownerId()).query(Boolean.class).single())
      throw new Unreadable("The document was deleted in the meantime.");

    var number = db.sql("select coalesce(max(number), 0) + 1 from document_version where document_id = ?").param(job.documentId()).query(Integer.class).single();
    var version = UUID.randomUUID();
    db.sql("""
      insert into document_version (id, org_id, document_id, number, sha256, storage_key, reading_key, file_name, media_type, embedding_model)
      values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """).params(version, job.orgId(), job.documentId(), number, job.sha256(), job.storageKey(), readingKey, job.fileName(), job.mediaType(), LocalEmbedding.NAME).update();

    var pageIds = layout.pages().stream().map(_ -> UUID.randomUUID()).toList();
    var pages = new ArrayList<Object[]>();
    for (int i = 0; i < pageIds.size(); i++) pages.add(new Object[] {pageIds.get(i), job.orgId(), job.documentId(), version, i + 1, layout.pages().get(i).width(), layout.pages().get(i).height()});
    database.batch.batchUpdate("insert into page (id, org_id, document_id, version_id, number, width, height) values (?, ?, ?, ?, ?, ?, ?)", pages);

    var rows = new ArrayList<Object[]>();
    var boxes = new ArrayList<Object[]>();
    for (int i = 0; i < passages.size(); i++) {
      var p = passages.get(i);
      var id = UUID.randomUUID();
      rows.add(new Object[] {id, job.orgId(), job.documentId(), pageIds.get(p.page() - 1), p.position(), p.headingPath(), p.body(), p.table() ? "table" : "text",
        Suspicion.of(p.headingPath() + "\n" + p.body()), java.util.Arrays.toString(vectors.get(i))});
      for (int b = 0; b < p.boxes().size(); b++) {
        var box = p.boxes().get(b);
        boxes.add(new Object[] {job.orgId(), job.documentId(), id, b + 1, box.x(), box.y(), box.w(), box.h()});
      }
    }
    database.batch.batchUpdate("insert into passage (id, org_id, document_id, page_id, position, heading_path, body, kind, suspicious, embedding) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::vector)", rows);
    database.batch.batchUpdate("insert into passage_box (org_id, document_id, passage_id, position, x, y, w, h) values (?, ?, ?, ?, ?, ?, ?, ?)", boxes);

    // From this line on, and only when all of the above is saved, readers search the new version.
    db.sql("update document set current_version_id = ? where id = ?").params(version, job.documentId()).update();
    db.sql("select audit_record('document', ?, null, null)").param(number > 1 ? "Published version " + number + " of “" + job.title() + "”" : "Added “" + job.title() + "”").query().singleRow();
    // Another server may have taken the job over because this one was slow. Then all of this is undone.
    if (db.sql("update ingestion_job set status = 'ready', finished_at = now() where id = ? and status = 'processing' and attempts = ?").params(job.id(), job.attempts()).update() == 0)
      throw new IllegalStateException("The job belongs to somebody else now");
  }

  private void fail(Job job, String readingKey, String reason) {
    database.inTransaction(() -> {
      if (database.db.sql("update ingestion_job set status = 'failed', reason = ?, finished_at = now() where id = ? and status = 'processing' and attempts = ?").params(reason, job.id(), job.attempts()).update() > 0)
        remove(job.storageKey());
      if (readingKey != null) remove(readingKey);
      return null;
    });
    log.info("Job {} failed: {}", job.id(), reason);
  }
  private void retry(Job job, String readingKey) {
    database.inTransaction(() -> {
      database.db.sql("update ingestion_job set status = 'waiting', next_try_at = now() + ? * interval '20 seconds' where id = ? and status = 'processing' and attempts = ?").params(job.attempts(), job.id(), job.attempts()).update();
      if (readingKey != null) remove(readingKey);
      return null;
    });
  }
  private void remove(String key) { database.db.sql("insert into file_removal (storage_key) values (?) on conflict do nothing").param(key).update(); }

  /** Takes away the files of deleted documents and failed uploads, until the store has done it. */
  @Scheduled(fixedDelay = 2000)
  void removeFiles() {
    for (var key : database.db.sql("select storage_key from file_removal order by attempts, asked_at limit 100").query(String.class).list()) {
      try {
        files.delete(key);
        database.db.sql("delete from file_removal where storage_key = ?").param(key).update();
      } catch (StoreUnavailable e) {
        database.db.sql("update file_removal set attempts = attempts + 1 where storage_key = ?").param(key).update();
        log.warn("The store did not delete a file. It is tried again", e);
        return;
      }
    }
  }

  @PreDestroy
  void close() { parsing.shutdownNow(); }
}
