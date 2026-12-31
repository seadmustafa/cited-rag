package io.github.seadmustafa.citedrag.ingestion;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** The worker's own connection, as app_ingest. Not a DataSource bean, so nothing else can get it by accident. */
@Component
class IngestDatabase {
  private final HikariDataSource pool;
  final JdbcTemplate batch;
  final JdbcClient db;
  private final TransactionTemplate transaction;

  IngestDatabase(@Value("${spring.datasource.url}") String url, Settings settings) {
    var config = new HikariConfig();
    config.setPoolName("ingestion");
    config.setJdbcUrl(url);
    config.setUsername(settings.ingestion().databaseUser());
    config.setPassword(settings.ingestion().databasePassword());
    config.setMaximumPoolSize(2);
    config.setMinimumIdle(0);
    config.setInitializationFailTimeout(-1);
    pool = new HikariDataSource(config);
    batch = new JdbcTemplate(pool);
    db = JdbcClient.create(batch);
    transaction = new TransactionTemplate(new JdbcTransactionManager(pool));
  }

  <T> T inTransaction(Supplier<T> work) { return transaction.execute(_ -> work.get()); }

  /** Inside one organisation, in the name of one person. The log takes the name from here. */
  <T> T as(UUID orgId, UUID personId, Supplier<T> work) {
    return inTransaction(() -> {
      db.sql("select set_config('app.org_id', ?, true), set_config('app.user_id', ?, true)").params(orgId.toString(), personId.toString()).query().singleRow();
      return work.get();
    });
  }

  @PreDestroy
  void close() { pool.close(); }
}
