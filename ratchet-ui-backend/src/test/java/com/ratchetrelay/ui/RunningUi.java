package com.ratchetrelay.ui;

import com.ratchetrelay.ui.crypto.MasterKey;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.CookieManager;
import java.net.HttpCookie;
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
 * the same ones, as a restart of a real install does. The log of each run goes next to the
 * directory.
 */
public final class RunningUi implements AutoCloseable {

  /** A passphrase the tests unlock with. */
  public static final String PASSPHRASE = "a long test passphrase";

  /**
   * A property value that leaves the property out: {@code ratchet.ui.tls.enabled} is false unless a
   * test gives this, or another value.
   */
  public static final String UNSET = "<unset>";

  private static final AtomicInteger RUNS = new AtomicInteger();
  private static final Pattern TOKEN = Pattern.compile("Setup token: (ratchet_[0-9A-Z]+)");
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Map<Path, Installation> INSTALLATIONS = new ConcurrentHashMap<>();
  private static final SecureRandom RANDOM = new SecureRandom();

  private final ConfigurableApplicationContext context;
  private final Path log;
  private final int managementPort;
  private volatile String scheme = "http";
  private volatile int port;
  private volatile SSLContext trust;
  private volatile Browser main;

  private RunningUi(ConfigurableApplicationContext context, Path log) {
    this.context = context;
    this.log = log;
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
    Map<String, String> all = new HashMap<>();
    all.put("ratchet.ui.db.url", install.databaseUrl());
    all.put("ratchet.ui.db.username", TestPostgres.username());
    all.put("ratchet.ui.db.password", TestPostgres.password());
    all.put("ratchet.ui.master-key", install.masterKey());
    all.putAll(properties);
    return run(installation, all, sources);
  }

  /**
   * Starts the application with no database and no master key preset: as a first start, the wizard
   * names them, or its config file does at a later start.
   *
   * @param installation the directory that names the installation (its config file is there)
   * @param properties the properties, the test's environment variables among them ({@link
   *     TestVariablesSource})
   * @return the running application
   */
  public static RunningUi startWithNothingSet(Path installation, Map<String, String> properties) {
    return run(installation, properties);
  }

  private static RunningUi run(
      Path installation, Map<String, String> properties, Class<?>... sources) {
    Path log =
        installation.toAbsolutePath().getParent().resolve("ui-" + RUNS.incrementAndGet() + ".log");
    Map<String, Object> all = new HashMap<>();
    all.put("server.port", "0");
    all.put("management.server.port", "0");
    all.put("logging.file.name", log.toString());
    // The config file goes to the installation's folder, as beside the jar: kept across its runs.
    all.put("spring.config.additional-location", "optional:file:" + folder(installation) + "/");
    // Argon2id at its lowest, so passphrases do not slow the tests (the KDF's own tests use the
    // real ones).
    all.put("ratchet.ui.passphrase.kdf", "m=1024,t=1,p=1");
    // Plain HTTP, as behind a proxy that ends TLS: the TLS step's own tests turn it back on.
    all.put("ratchet.ui.tls.enabled", "false");
    all.putAll(properties);
    all.values().removeIf(UNSET::equals);
    // As command line arguments: they win over application.properties, as an operator's flags
    // do.
    List<String> args = new ArrayList<>();

    for (Map.Entry<String, Object> e : all.entrySet()) {
      args.add("--" + e.getKey() + "=" + e.getValue());
    }

    List<Class<?>> beans =
        new ArrayList<>(
            List.of(
                RatchetUiApplication.class,
                TestAdminsSource.class,
                TestSmtpTlsSource.class,
                TestVariablesSource.class));
    beans.addAll(List.of(sources));
    ConfigurableApplicationContext context =
        new SpringApplicationBuilder(beans.toArray(new Class<?>[0]))
            .run(args.toArray(new String[0]));
    return new RunningUi(context, log);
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
   * @return {@code http://localhost:<port>}: a public URL the redirects of a sign-in come back to
   */
  public String baseUrl() {
    return scheme + "://localhost:" + port;
  }

  /**
   * @return the port the app's browsers reach
   */
  public int port() {
    return port;
  }

  /**
   * The app now serves HTTPS on a port: the default browser, and every new one, go there, trusting
   * only what {@code trust} trusts. Browsers made before keep plain HTTP.
   *
   * @param httpsPort the port
   * @param trusted what the browsers trust
   */
  public void servesHttps(int httpsPort, SSLContext trusted) {
    scheme = "https";
    port = httpsPort;
    trust = trusted;
    main = new Browser("localhost");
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

  /**
   * Opens a setup session and does the master key and public URL steps: the key's copy confirmed,
   * public URL https://ui.example.com.
   */
  public void setupThroughPublicUrl() {
    setupThroughPublicUrl("https://ui.example.com");
  }

  /**
   * Opens a setup session and does the master key and public URL steps: the key's copy confirmed
   * (the database and the key are preset, from the start), then the public URL.
   *
   * @param publicUrl the public URL ({@link #baseUrl()} for sign-ins that come back here)
   */
  public void setupThroughPublicUrl(String publicUrl) {
    openSetupSession();
    expect(200, put("/api/setup/master-key", "{\"keyStored\":true}"));
    expect(200, put("/api/setup/public-url", "{\"url\":\"" + publicUrl + "\"}"));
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
    private final String scheme = RunningUi.this.scheme;
    private final int port = RunningUi.this.port;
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
