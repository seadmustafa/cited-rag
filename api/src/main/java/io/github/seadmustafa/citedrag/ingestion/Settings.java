package io.github.seadmustafa.citedrag.ingestion;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("cited-rag")
record Settings(Ingestion ingestion, Files files) {
  record Ingestion(String databaseUser, String databasePassword, int maxPages, Duration maxTime, String demo) {}
  record Files(String endpoint, String region, String bucket, String accessKey, String secretKey) {}
}
