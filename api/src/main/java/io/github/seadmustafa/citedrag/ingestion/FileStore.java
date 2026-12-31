package io.github.seadmustafa.citedrag.ingestion;

import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyExistsException;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

/** Original files, in any S3-compatible store. Only this server talks to it, and never before the database has said yes. */
@Component
class FileStore {
  private final S3Client s3;
  private final String bucket;

  FileStore(Settings settings) {
    var files = settings.files();
    bucket = files.bucket();
    s3 = S3Client.builder().endpointOverride(URI.create(files.endpoint())).region(Region.of(files.region())).forcePathStyle(true)
      .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(files.accessKey(), files.secretKey())))
      .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(3)).socketTimeout(Duration.ofSeconds(30))).build();
  }

  /** The name says nothing about the file, only which organisation it belongs to. */
  String put(UUID orgId, byte[] content, String mediaType) {
    var key = orgId + "/" + UUID.randomUUID();
    ask(() -> {
      try { return write(key, content, mediaType); }
      catch (NoSuchBucketException e) {
        try { s3.createBucket(b -> b.bucket(bucket)); } catch (BucketAlreadyOwnedByYouException | BucketAlreadyExistsException _) { }
        return write(key, content, mediaType);
      }
    });
    return key;
  }
  private Object write(String key, byte[] content, String mediaType) { return s3.putObject(b -> b.bucket(bucket).key(key).contentType(mediaType), RequestBody.fromBytes(content)); }

  byte[] get(String key) { return ask(() -> s3.getObjectAsBytes(b -> b.bucket(bucket).key(key)).asByteArray()); }

  /** Also succeeds when there is nothing to delete. */
  void delete(String key) {
    ask(() -> {
      try { return s3.deleteObject(b -> b.bucket(bucket).key(key)); } catch (NoSuchBucketException _) { return null; }
    });
  }

  private static <T> T ask(Supplier<T> request) {
    try { return request.get(); } catch (SdkException e) { throw new StoreUnavailable(e); }
  }

  @PreDestroy
  void close() { s3.close(); }
}
