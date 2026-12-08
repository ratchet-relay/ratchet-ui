package com.ratchetrelay.ui;

import com.ratchetrelay.ui.crypto.MasterKey;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole application, started in this JVM on free ports, with a browser-like HTTP client that
 * keeps cookies and sends the CSRF header as the single-page app does. More browsers (each with its
 * own cookies) come from {@link #freshClient()}. UI admins are those with a proven certificate, and
 * whoever a test names through {@link #admins()}.
 *
 * <p>A directory names an installation: its first start makes a new PostgreSQL database ({@link
 * TestPostgres}) and a new master key for it, and every later start with the same directory gets
 * the same ones, as a restart of a real install does. Each run writes the operator's config file in
 * that directory ({@link #configFile}): HTTPS on a free port with a certificate for {@code
 * localhost} from a test CA that the browsers trust, the public URL {@code
 * https://localhost:<port>}, the TLS certificate and key, the database and the master key from the
 * test variables {@code TEST_*} (given as properties). With the property {@code
 * ratchet.ui.plain-http} it is plain HTTP and {@code http://localhost:<port>} instead. A test with
 * its own file uses {@link #startWith}. The log of each run goes next to the directory.
 */
public final class RunningUi implements AutoCloseable {

  /** A passphrase the tests unlock with. */
  public static final String PASSPHRASE = "a long test passphrase";

  private static final AtomicInteger RUNS = new AtomicInteger();
  private static final Pattern TOKEN = Pattern.compile("Setup token: (ratchet_[0-9A-Z]+)");
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Map<Path, Installation> INSTALLATIONS = new ConcurrentHashMap<>();
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final TestServerCertificates.Issued TLS = TestServerCertificates.localhost();

  private final ConfigurableApplicationContext context;
  private final Path log;
  private final String scheme;
  private final SSLContext trust;
  private final int port;
  private final int managementPort;
  private final Browser main;

  private RunningUi(ConfigurableApplicationContext context, Path log, SSLContext trust) {
    this.context = context;
    this.log = log;
    this.trust = trust;
    this.scheme = trust == null ? "http" : "https";
    this.port = Integer.parseInt(context.getEnvironment().getRequiredProperty("local.server.port"));
    this.managementPort =
        Integer.parseInt(context.getEnvironment().getRequiredProperty("local.management.port"));
    this.main = new Browser("localhost");
  }

  /**
   * Starts the application.
   *
   * @param installation the directory that names the installation
   * @param properties more properties (presets); they win over the installation's database and
   *     master key
   * @return the running application
   */
  public static RunningUi start(Path installation, Map<String, String> properties) {
    return start(installation, properties, new Class<?>[0]);
  }

  /**
   * Starts the application with more bean sources (fakes put in place of real beans, as
   * {@code @Primary}).
   *
   * @param installation the directory that names the installation
   * @param properties more properties (presets)
   * @param sources more sources
   * @return the running application
   */
  public static RunningUi start(
      Path installation, Map<String, String> properties, Class<?>... sources) {
    Installation install = installation(installation);
    int port = freePort();
    Map<String, String> all = new HashMap<>();
    all.put("TEST_DB_URL", install.databaseUrl());
    all.put("TEST_DB_USERNAME", TestPostgres.username());
    all.put("TEST_DB_PASSWORD", TestPostgres.password());
    all.put("TEST_MASTER_KEY", install.masterKey());
    all.put("TEST_TLS_CERTIFICATE", TLS.certificatePem());
    all.put("TEST_TLS_KEY", TLS.keyPem());
    all.putAll(properties);
    boolean plain = Boolean.parseBoolean(all.get("ratchet.ui.plain-http"));
    String url = (plain ? "http" : "https") + "://localhost:" + port;
    SSLContext trust = plain ? null : TLS.trust();
    return run(installation, configFile(port, url, !plain), all, trust, sources);
  }

  /**
   * Starts the application with a config file of the test's own (and nothing else preset: no plain
   * HTTP, no test variables).
   *
   * @param installation the directory that names the installation (the file is written there)
   * @param configFile the file's text, or null to write none
   * @param properties the properties, the variables the file names among them
   * @param trust what the browsers trust when the app serves HTTPS, or null for plain HTTP
   * @return the running application
   */
  public static RunningUi startWith(
      Path installation, String configFile, Map<String, String> properties, SSLContext trust) {
    return run(installation, configFile, properties, trust);
  }

  /**
   * A config file as the template, with the test variables' names.
   *
   * @param port the port
   * @param publicUrl the public URL
   * @param tls whether it names the TLS variables {@code TEST_TLS_CERTIFICATE} and {@code
   *     TEST_TLS_KEY}
   * @return the file's text
   */
  public static String configFile(int port, String publicUrl, boolean tls) {
    String certificate =
        tls
            ? """
                tls:
                  certificate: ${TEST_TLS_CERTIFICATE}
                  key: ${TEST_TLS_KEY}
            """
            : "";
    return """
    server:
      port: %d
    ratchet:
      ui:
        public-url: %s
    %s    db:
          url: ${TEST_DB_URL}
          username: ${TEST_DB_USERNAME}
          password: ${TEST_DB_PASSWORD}
        master-key: ${TEST_MASTER_KEY}
    """
        .formatted(port, publicUrl, certificate);
  }

  /**
   * A port free now, below the ephemeral range: the OS hands out ephemeral ports (outgoing
   * connections, port 0) in the moment between this check and the app binding it.
   *
   * @return the port
   */
  public static int freePort() {
    for (int i = 0; i < 100; i++) {
      int port = 20_000 + RANDOM.nextInt(20_000);

      try (ServerSocket socket = new ServerSocket(port)) {
        return socket.getLocalPort();
      } catch (IOException e) {
        // taken: try another
      }
    }

    throw new IllegalStateException("no free port between 20000 and 40000");
  }

  private static RunningUi run(
      Path installation,
      String configFile,
      Map<String, String> properties,
      SSLContext trust,
      Class<?>... sources) {
    Path log =
        installation.toAbsolutePath().getParent().resolve("ui-" + RUNS.incrementAndGet() + ".log");
    Path file = folder(installation).resolve("ratchet-ui.yml");

    if (configFile != null) {
      try {
        Files.writeString(file, configFile);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    Map<String, Object> all = new HashMap<>();
    // Not 0: an ephemeral port may be one a fake provider holds on 127.0.0.1 (the wildcard bind
    // still succeeds on macOS), and then that fake answers.
    all.put("management.server.port", String.valueOf(freePort()));
    all.put("logging.file.name", log.toString());
    all.put("spring.config.additional-location", "file:" + file);
    // Argon2id at its lowest, so passphrases do not slow the tests (the KDF's own tests use the
    // real ones).
    all.put("ratchet.ui.passphrase.kdf", "m=1024,t=1,p=1");
    all.putAll(properties);
    // As command line arguments: they win over application.properties, as an operator's flags
    // do.
    List<String> args = new ArrayList<>();

    for (Map.Entry<String, Object> e : all.entrySet()) {
      args.add("--" + e.getKey() + "=" + e.getValue());
    }

    List<Class<?>> beans =
        new ArrayList<>(
            List.of(RatchetUiApplication.class, TestAdminsSource.class, TestSmtpTlsSource.class));
    beans.addAll(List.of(sources));
    ConfigurableApplicationContext context =
        new SpringApplicationBuilder(beans.toArray(new Class<?>[0]))
            .run(args.toArray(new String[0]));
    return new RunningUi(context, log, trust);
  }

  /**
   * The folder of an installation, made when missing: its config file is written there.
   *
   * @param installation the directory that names it
   * @return the folder
   */
  public static Path folder(Path installation) {
    Path folder = installation.toAbsolutePath().normalize();

    try {
      Files.createDirectories(folder);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }

    return folder;
  }

  public static RunningUi start(Path installation) {
    return start(installation, Map.of());
  }

  /**
   * Opens a connection to an installation's database, as its user.
   *
   * @param installation the directory that names it
   * @return the connection
   * @throws SQLException when it cannot connect
   */
  public static Connection connect(Path installation) throws SQLException {
    return DriverManager.getConnection(
        installation(installation).databaseUrl(), TestPostgres.username(), TestPostgres.password());
  }

  /**
   * The database and master key of an installation, made at its first use.
   *
   * @param installation the directory that names it
   * @return the installation
   */
  public static Installation installation(Path installation) {
    return INSTALLATIONS.computeIfAbsent(
        installation.toAbsolutePath().normalize(),
        p -> new Installation(TestPostgres.newDatabase(), MasterKey.generate(RANDOM).toBase64()));
  }

  /**
   * @return everything this run logged so far: tests check that no secret reached it
   */
  public String logText() {
    try {
      return Files.readString(log, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The setup token printed by this run. */
  public String token() {
    try {
      Matcher m = TOKEN.matcher(Files.readString(log, StandardCharsets.UTF_8));
      String found = null;

      while (m.find()) {
        found = m.group(1);
      }

      if (found == null) {
        throw new IllegalStateException("no setup token in " + log);
      }

      return found;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * @return {@code https://localhost:<port>} ({@code http://} on plain HTTP): a public URL the
   *     redirects of a sign-in come back to
   */
  public String baseUrl() {
    return scheme + "://localhost:" + port;
  }

  /**
   * @return the default browser
   */
  public Browser browser() {
    return main;
  }

  /** Opens a setup session with this run's token. */
  public void openSetupSession() {
    main.openSetupSession();
  }

  /**
   * @return who the application takes for UI admins: the real check, and whom a test grants
   */
  public TestUiAdmins admins() {
    return context.getBean(TestUiAdmins.class);
  }

  public Reply get(String path) {
    return main.get(path);
  }

  public Reply management(String path) {
    return main.send(HttpRequest.newBuilder(uri(managementPort, path)).GET(), false);
  }

  public Reply post(String path, String json) {
    return main.post(path, json);
  }

  public Reply postWithoutCsrf(String path, String json) {
    return main.postWithoutCsrf(path, json);
  }

  public Reply put(String path, String json) {
    return main.put(path, json);
  }

  public Reply patch(String path, String json) {
    return main.patch(path, json);
  }

  public Reply delete(String path) {
    return main.delete(path);
  }

  /**
   * A bean of the running application.
   *
   * @param type its type
   * @param <T> its type
   * @return the bean
   */
  public <T> T bean(Class<T> type) {
    return context.getBean(type);
  }

  /** The wizard through the master key step: a setup session, the key bound. */
  public void setupThroughMasterKey() {
    openSetupSession();
    expect(200, put("/api/setup/master-key", "{\"keyStored\":true}"));
  }

  /**
   * Checks a status.
   *
   * @param status the status expected
   * @param reply the answer
   * @return the answer
   */
  public static Reply expect(int status, Reply reply) {
    if (reply.status() != status) {
      throw new AssertionError("expected HTTP " + status + ", got " + reply);
    }

    return reply;
  }

  /** A new browser on the same server: no session, no cookies. */
  public Browser freshClient() {
    return new Browser("localhost");
  }

  /**
   * A new browser that reaches the server by another address, so the server sees another client
   * address: {@code [::1]} (IPv6 loopback) instead of 127.0.0.1.
   *
   * @param host the host, such as {@code [::1]}
   * @return the browser
   */
  public Browser freshClient(String host) {
    return new Browser(host);
  }

  @Override
  public void close() {
    context.close();
  }

  private static URI uri(int port, String path) {
    return URI.create("http://localhost:" + port + path);
  }

  /**
   * A browser: its own cookies; follows redirects by hand, across hosts (the UI and a fake
   * provider).
   */
  public final class Browser {

    private final String host;
    private final CookieManager cookies = new BehindTls();
    private final Map<String, String> headers = new LinkedHashMap<>();
    private final HttpClient http;

    private Browser(String host) {
      this.host = host;
      HttpClient.Builder b =
          HttpClient.newBuilder()
              .cookieHandler(cookies)
              .version(HttpClient.Version.HTTP_1_1)
              .connectTimeout(Duration.ofSeconds(10));

      if (trust != null) {
        b.sslContext(trust);
      }

      this.http = b.build();
    }

    private URI here(String path) {
      return URI.create(scheme + "://" + host + ":" + port + path);
    }

    /**
     * Sends a header with every later request (such as {@code X-Forwarded-For}).
     *
     * @param name the name
     * @param value the value
     * @return this browser
     */
    public Browser header(String name, String value) {
      headers.put(name, value);
      return this;
    }

    /** Opens a setup session with this run's token. */
    public void openSetupSession() {
      Reply r = post("/api/setup/session", "{\"token\":\"" + token() + "\"}");

      if (r.status() != 204) {
        throw new IllegalStateException("setup session refused: " + r);
      }
    }

    public Reply get(String path) {
      return send(HttpRequest.newBuilder(here(path)).GET(), true);
    }

    public Reply post(String path, String json) {
      return send(withJson(path).POST(HttpRequest.BodyPublishers.ofString(json)), true);
    }

    public Reply postWithoutCsrf(String path, String json) {
      return send(withJson(path).POST(HttpRequest.BodyPublishers.ofString(json)), false);
    }

    public Reply put(String path, String json) {
      return send(withJson(path).PUT(HttpRequest.BodyPublishers.ofString(json)), true);
    }

    public Reply patch(String path, String json) {
      return send(withJson(path).method("PATCH", HttpRequest.BodyPublishers.ofString(json)), true);
    }

    public Reply delete(String path) {
      return send(HttpRequest.newBuilder(here(path)).DELETE(), true);
    }

    /**
     * Goes to a page and follows the redirects (at most 10), as a browser does.
     *
     * @param pathOrUrl a path on the UI, or an absolute URL
     * @return the last address and its answer
     */
    public Visit browse(String pathOrUrl) {
      URI at = pathOrUrl.startsWith("http") ? URI.create(pathOrUrl) : here(pathOrUrl);
      List<URI> path = new ArrayList<>();

      for (int hop = 0; hop < 10; hop++) {
        path.add(at);
        HttpResponse<String> r = raw(HttpRequest.newBuilder(at).GET());
        String location = r.headers().firstValue("Location").orElse(null);

        if (r.statusCode() / 100 != 3 || location == null) {
          return new Visit(at, path, reply(r));
        }

        at = at.resolve(location);
      }

      throw new IllegalStateException("more than 10 redirects: " + path);
    }

    /**
     * Signs in through a login method: from {@code /oauth2/authorization/<slug>} through the
     * provider and back.
     *
     * @param slug the method
     * @return where the browser ended: {@code /}, or {@code /?signin=...}
     */
    public String signIn(String slug) {
      Visit v = browse("/oauth2/authorization/" + slug);
      URI at = v.at();
      return at.getRawPath() + (at.getRawQuery() == null ? "" : "?" + at.getRawQuery());
    }

    /**
     * A cookie's value.
     *
     * @param name its name
     * @return the value, or null
     */
    public String cookie(String name) {
      for (HttpCookie c : cookies.getCookieStore().getCookies()) {
        if (c.getName().equals(name)) {
          return c.getValue();
        }
      }

      return null;
    }

    private HttpRequest.Builder withJson(String path) {
      return HttpRequest.newBuilder(here(path)).header("Content-Type", "application/json");
    }

    private Reply send(HttpRequest.Builder request, boolean csrf) {
      if (csrf) {
        if (cookie("XSRF-TOKEN") == null) {
          raw(HttpRequest.newBuilder(here("/api/setup")).GET());
        }

        String value = cookie("XSRF-TOKEN");

        if (value != null) {
          request.header("X-XSRF-TOKEN", value);
        }
      }

      return reply(raw(request));
    }

    private HttpResponse<String> raw(HttpRequest.Builder request) {
      for (Map.Entry<String, String> h : headers.entrySet()) {
        request.header(h.getKey(), h.getValue());
      }

      try {
        return http.send(
            request.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
      } catch (HttpTimeoutException e) {
        throw new UncheckedIOException(
            new HttpTimeoutException(e.getMessage() + "; the threads:\n" + threads()));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      }
    }
  }

  /** Every thread's stack, so a request that hangs shows where the UI waited. */
  private static String threads() {
    StringBuilder dump = new StringBuilder();

    for (Map.Entry<Thread, StackTraceElement[]> t : Thread.getAllStackTraces().entrySet()) {
      dump.append('"')
          .append(t.getKey().getName())
          .append("\" ")
          .append(t.getKey().getState())
          .append('\n');

      for (StackTraceElement frame : t.getValue()) {
        dump.append("    at ").append(frame).append('\n');
      }
    }

    return dump.toString();
  }

  /** An answer, once {@link ApiShapes} has held it to the OpenAPI document. */
  private static Reply reply(HttpResponse<String> r) {
    String contentType = r.headers().firstValue("Content-Type").orElse("");
    String path = r.request().uri().getRawPath();
    ApiShapes.check(r.request().method(), path, r.statusCode(), contentType, r.body());
    return new Reply(
        r.statusCode(),
        r.body(),
        r.headers().firstValue("Content-Type").orElse(""),
        r.headers().allValues("Set-Cookie"),
        r.headers().firstValue("Retry-After").orElse(null),
        r.headers());
  }

  /**
   * A cookie jar that sends {@code Secure} cookies over plain http too, as a browser does when a
   * proxy in front of the UI ends TLS: the UI marks its cookies {@code Secure} once its public URL
   * is https.
   */
  private static final class BehindTls extends CookieManager {

    @Override
    public Map<String, List<String>> get(URI uri, Map<String, List<String>> requestHeaders)
        throws IOException {
      if (!"http".equals(uri.getScheme())) {
        return super.get(uri, requestHeaders);
      }

      try {
        return super.get(
            new URI(
                "https",
                uri.getUserInfo(),
                uri.getHost(),
                uri.getPort(),
                uri.getPath(),
                uri.getQuery(),
                null),
            requestHeaders);
      } catch (URISyntaxException e) {
        throw new IllegalArgumentException(e);
      }
    }
  }

  /**
   * An installation of the UI under test.
   *
   * @param databaseUrl its database
   * @param masterKey its master key, base64
   */
  public record Installation(String databaseUrl, String masterKey) {}

  /** Where a browse ended: the last address, every address on the way, and the last answer. */
  public record Visit(URI at, List<URI> path, Reply reply) {}

  /** An HTTP answer. */
  public record Reply(
      int status,
      String body,
      String contentType,
      List<String> setCookies,
      String retryAfter,
      HttpHeaders headers) {

    /**
     * One header of this answer.
     *
     * @param name the header's name
     * @return its first value, or null when the answer has no such header
     */
    public String header(String name) {
      return headers.firstValue(name).orElse(null);
    }

    /**
     * The {@code Set-Cookie} header of one cookie in this answer.
     *
     * @param name the cookie's name
     * @return the header, or null when this answer sets no such cookie
     */
    public String setCookie(String name) {
      for (String c : setCookies) {
        if (c.startsWith(name + "=")) {
          return c;
        }
      }

      return null;
    }

    public JsonNode json() {
      return JSON.readTree(body);
    }

    /** The state of a wizard step, by id, in a {@code GET /api/setup} body. */
    public String step(String id) {
      for (JsonNode s : json().get("steps")) {
        if (s.get("id").asString().equals(id)) {
          return s.get("state").asString();
        }
      }

      throw new IllegalArgumentException("no step " + id + " in " + body);
    }
  }
}
