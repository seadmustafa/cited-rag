package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.Harbour;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

/** The harbour with the real demo documents, read once by the real worker and kept for all tests of the class. */
public abstract class DemoHarbour extends Harbour {
  @Autowired private IngestDatabase database;
  @Autowired private FileStore store;
  @Autowired private Settings settings;
  private static Class<?> loadedFor;

  @Override
  @BeforeEach
  protected void startAfresh() {
    if (loadedFor == getClass()) return;
    super.startAfresh();
    owner.sql("delete from document").update();
    var i = settings.ingestion();
    try {
      new DemoDocuments(database, store, new Settings(new Settings.Ingestion(i.databaseUser(), i.databasePassword(), i.maxPages(), i.maxTime(), "../demo/files"), settings.files())).run(null);
      for (var end = Instant.now().plus(Duration.ofSeconds(60)); left() > 0; Thread.sleep(100)) if (Instant.now().isAfter(end)) throw new AssertionError("The demo documents are not ready");
    } catch (java.io.IOException | InterruptedException e) { throw new IllegalStateException(e); }
    loadedFor = getClass();
  }
  private int left() { return owner.sql("select count(*) from ingestion_job where status <> 'ready'").query(Integer.class).single(); }
}
