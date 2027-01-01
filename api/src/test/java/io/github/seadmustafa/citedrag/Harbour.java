package io.github.seadmustafa.citedrag;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * The whole application on a real PostgreSQL, with the invented organisations of the demo and signed
 * tokens. The pool has one connection, so every request reuses the connection of the one before.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class Harbour {
  static final String ISSUER = "http://keycloak.test/realms/cited-rag";
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg18").asCompatibleSubstituteFor("postgres"));
  static final RSAKey KEY = key();
  static final HttpServer KEYS = publish(KEY);
  static final GenericContainer<?> FILES = new GenericContainer<>("versity/versitygw:v1.12.0").withEnv("ROOT_ACCESS_KEY", "cited-rag").withEnv("ROOT_SECRET_KEY", "files-local-only")
    .withCommand("posix", "/tmp").withExposedPorts(7070);
  static { Startables.deepStart(POSTGRES, FILES).join(); }
  private static S3Client store;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry to) {
    to.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    to.add("spring.datasource.hikari.maximum-pool-size", () -> 1);
    to.add("spring.flyway.user", POSTGRES::getUsername);
    to.add("spring.flyway.password", POSTGRES::getPassword);
    to.add("spring.flyway.locations", () -> "classpath:db/migration,classpath:db/demo");
    to.add("cited-rag.files.endpoint", Harbour::storeAddress);
    to.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
    to.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> "http://localhost:" + KEYS.getAddress().getPort() + "/");
  }

  /** The API's own connection, as app_reader. */
  @Autowired protected JdbcClient db;
  @LocalServerPort private int port;

  /** The owner of the tables, to prepare and inspect. The application never has this. */
  private static final DriverManagerDataSource OWNER = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
  protected static final JdbcClient owner = JdbcClient.create(OWNER);

  protected static String ownerUrl() { return POSTGRES.getJdbcUrl(); }

  @BeforeEach
  protected void startAfresh() {
    owner.sql("truncate organisation cascade").update();
    owner.sql("truncate app_user cascade").update();
    owner.sql("delete from file_removal").update();
    new ResourceDatabasePopulator(new ClassPathResource("db/demo/R__demo.sql"), new ClassPathResource("documents.sql")).execute(OWNER);
    // One passage on every page, so that there is text to leak.
    owner.sql("""
      insert into passage (org_id, document_id, page_id, position, body, kind, embedding)
      select p.org_id, p.document_id, p.id, 1, 'Text of ' || d.title, 'text', array_fill(0.1, array[384])::vector
      from page p join document d on d.id = p.document_id
      """).update();
  }

  /** The demo data uses hashes of short names as ids. */
  public static UUID id(String name) {
    try {
      var hex = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(name.getBytes(StandardCharsets.UTF_8)));
      return UUID.fromString(hex.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"));
    } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }

  // ---- the file store, seen from behind

  private static String storeAddress() { return "http://" + FILES.getHost() + ":" + FILES.getMappedPort(7070); }
  private static S3Client store() {
    if (store == null) store = S3Client.builder().endpointOverride(java.net.URI.create(storeAddress())).region(Region.US_EAST_1).forcePathStyle(true)
      .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("cited-rag", "files-local-only"))).build();
    return store;
  }
  protected boolean stored(String key) {
    try { store().headObject(b -> b.bucket("cited-rag").key(key)); return true; } catch (NoSuchKeyException e) { return false; }
  }
  protected String put(String content) {
    try { store().createBucket(b -> b.bucket("cited-rag")); } catch (BucketAlreadyOwnedByYouException _) { }
    store().putObject(b -> b.bucket("cited-rag").key("test"), RequestBody.fromString(content));
    return "test";
  }

  // ---- requests

  protected static final TypedList LIST = new TypedList();
  protected static final class TypedList extends org.springframework.core.ParameterizedTypeReference<List<Map<String, Object>>> {}

  protected RestTestClient.ResponseSpec call(String token, HttpMethod method, String path, Object body) {
    var request = RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build().method(method).uri(path);
    if (token != null) request.header("Authorization", "Bearer " + token);
    if (body != null) request.body(body);
    return request.exchange();
  }
  protected RestTestClient.ResponseSpec raw(String token, String path, String json) {
    return RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build().method(HttpMethod.PATCH).uri(path)
      .header("Authorization", "Bearer " + token).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(json).exchange();
  }
  protected RestTestClient.ResponseSpec get(String who, String path) { return call(token(who), HttpMethod.GET, path, null); }
  protected RestTestClient.ResponseSpec patch(String who, String path, Object body) { return call(token(who), HttpMethod.PATCH, path, body); }
  protected RestTestClient.ResponseSpec grant(String who, String document, String... groups) {
    return call(token(who), HttpMethod.PUT, "/api/documents/" + id(document) + "/grants", Map.of("groupIds", java.util.Arrays.stream(groups).map(Harbour::id).toList()));
  }
  protected List<Map<String, Object>> list(String who, String path) { return get(who, path).expectStatus().isOk().expectBody(LIST).returnResult().getResponseBody(); }
  protected List<Object> titles(String who) { return list(who, "/api/documents").stream().map(d -> d.get("title")).toList(); }

  // ---- tokens

  /** The token Keycloak gives one of the demo people. */
  protected static String token(String who) { return token(who, _ -> {}); }

  protected static String token(String who, Consumer<JWTClaimsSet.Builder> change) {
    var org = switch (who) { case "sami" -> null; case "anja", "leo" -> "brygga"; default -> "halden"; };
    var claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience("cited-rag-api").subject("keycloak-" + who)
      .claim("email", who + "@" + (org == null ? "cited-rag" : org) + ".example").claim("email_verified", true).claim("name", who)
      .claim("organization", org == null ? null : List.of(org)).expirationTime(Date.from(Instant.now().plusSeconds(300)));
    change.accept(claims);
    return sign(claims.build(), KEY);
  }

  protected static String sign(JWTClaimsSet claims, RSAKey key) {
    try {
      var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims);
      token.sign(new RSASSASigner(key));
      return token.serialize();
    } catch (JOSEException e) { throw new IllegalStateException(e); }
  }

  protected static RSAKey key() {
    try { return new RSAKeyGenerator(2048).keyID("test").generate(); } catch (JOSEException e) { throw new IllegalStateException(e); }
  }

  private static HttpServer publish(RSAKey key) {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      var body = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
      server.createContext("/", exchange -> {
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        try (var out = exchange.getResponseBody()) { out.write(body); }
      });
      server.start();
      return server;
    } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
  }
}
