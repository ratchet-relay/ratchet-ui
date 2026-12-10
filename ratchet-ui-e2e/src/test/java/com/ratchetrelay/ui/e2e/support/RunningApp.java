package com.ratchetrelay.ui.e2e.support;

import com.ratchetrelay.ui.TestPostgres;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * The packaged application under test, one per test class: the backend's boot jar (frontend inside)
 * started with {@code java -jar} on a new database ({@link TestPostgres}), a new master key and
 * free ports, as an operator would start it: its config file ({@code target/e2e-logs/<class>.yml},
 * named by {@code SPRING_CONFIG_ADDITIONAL_LOCATION}) gives the port and the public URL and names
 * the default variables, and {@code RATCHET_UI_PLAIN_HTTP} lets it serve plain HTTP, as the local
 * image does. Its output goes to {@code target/e2e-logs/<class>.log}; the setup token is read from
 * it. Register it as a static field with {@code @RegisterExtension}.
 */
public final class RunningApp implements BeforeAllCallback, AfterAllCallback {

  private static final Pattern SETUP_TOKEN = Pattern.compile("Setup token: (\\S+)");
  private static final Duration START_TIME = Duration.ofSeconds(90);
  private static final Duration STOP_TIME = Duration.ofSeconds(20);
  private static final Duration TOKEN_TIME = Duration.ofSeconds(10);
  private static final int LAST_LINES = 40;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final CompletableFuture<String> setupToken = new CompletableFuture<>();
  private final Deque<String> lastLines = new ArrayDeque<>();
  private final HttpClient http = HttpClient.newHttpClient();

  private Process process;
  private Thread killer;
  private String baseUrl;
  private String databaseUrl;

  @Override
  public void beforeAll(ExtensionContext context) {
    String name = context.getRequiredTestClass().getSimpleName();
    int port = freePort();
    baseUrl = "http://localhost:" + port;
    Path configFile = E2eFiles.logs().resolve(name + ".yml");
    writeConfigFile(configFile, port, baseUrl);
    ProcessBuilder builder = new ProcessBuilder(command()).redirectErrorStream(true);
    databaseUrl = TestPostgres.newDatabase();
    environment(builder.environment(), configFile, databaseUrl);
    process = start(builder);
    killer = new Thread(process::destroyForcibly, "kill-" + name);
    Runtime.getRuntime().addShutdownHook(killer);
    Path log = E2eFiles.logs().resolve(name + ".log");
    InputStream output = process.getInputStream();
    Thread.ofPlatform().daemon().name("output-" + name).start(() -> copy(output, log));
    awaitReady();
  }

  @Override
  public void afterAll(ExtensionContext context) throws InterruptedException {
    if (process == null) {
      return;
    }

    process.destroy();

    if (!process.waitFor(STOP_TIME.toSeconds(), TimeUnit.SECONDS)) {
      process.destroyForcibly().waitFor();
    }

    Runtime.getRuntime().removeShutdownHook(killer);
  }

  /**
   * @return where the application answers, {@code http://localhost:<port>}
   */
  public String baseUrl() {
    return baseUrl;
  }

  /**
   * @return the setup token the application printed at its start (only a fresh install prints one)
   */
  public String setupToken() {
    try {
      return setupToken.get(TOKEN_TIME.toSeconds(), TimeUnit.SECONDS);
    } catch (TimeoutException e) {
      throw failure("printed no setup token");
    } catch (ExecutionException e) {
      throw new IllegalStateException(e.getCause());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  /**
   * Runs one SQL statement on the application's database, for what no screen or endpoint can do in
   * a test: approving a registration needs a UI admin, which only a cluster's certificate proves.
   *
   * @param sql the statement, with {@code ?} for each parameter
   * @param params the parameters
   * @return the rows changed
   */
  public int update(String sql, Object... params) {
    try (Connection c =
            DriverManager.getConnection(
                databaseUrl, TestPostgres.username(), TestPostgres.password());
        PreparedStatement statement = c.prepareStatement(sql)) {
      for (int i = 0; i < params.length; i++) {
        statement.setObject(i + 1, params[i]);
      }

      return statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException("cannot run " + sql, e);
    }
  }

  private static List<String> command() {
    String java =
        ProcessHandle.current()
            .info()
            .command()
            .orElseThrow(() -> new IllegalStateException("cannot tell this JVM's java command"));
    return List.of(java, "-jar", E2eFiles.applicationJar().toString());
  }

  /** The operator's config file, as the template with the default variable names. */
  private static void writeConfigFile(Path file, int port, String publicUrl) {
    String text =
        """
        server:
          port: %d
        ratchet:
          ui:
            public-url: %s
            db:
              url: ${RATCHET_UI_DB_URL}
              username: ${RATCHET_UI_DB_USERNAME}
              password: ${RATCHET_UI_DB_PASSWORD}
            master-key: ${RATCHET_UI_MASTER_KEY}
        """
            .formatted(port, publicUrl);

    try {
      Files.writeString(file, text);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Only what the tests set: nothing of the caller's own installation leaks in. */
  private static void environment(Map<String, String> env, Path configFile, String databaseUrl) {
    env.keySet().removeIf(k -> k.startsWith("RATCHET_UI_") || k.startsWith("SPRING_"));
    env.put("SPRING_CONFIG_ADDITIONAL_LOCATION", "file:" + configFile.toAbsolutePath());
    env.put("RATCHET_UI_PLAIN_HTTP", "true");
    env.put("RATCHET_UI_DB_URL", databaseUrl);
    env.put("RATCHET_UI_DB_USERNAME", TestPostgres.username());
    env.put("RATCHET_UI_DB_PASSWORD", TestPostgres.password());
    env.put("RATCHET_UI_MASTER_KEY", masterKey());
    env.put("MANAGEMENT_SERVER_PORT", Integer.toString(freePort()));
  }

  private static String masterKey() {
    byte[] key = new byte[32];
    RANDOM.nextBytes(key);
    return Base64.getEncoder().encodeToString(key);
  }

  private static int freePort() {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      return socket.getLocalPort();
    } catch (IOException e) {
      throw new UncheckedIOException("cannot find a free port", e);
    }
  }

  private static Process start(ProcessBuilder builder) {
    try {
      return builder.start();
    } catch (IOException e) {
      throw new UncheckedIOException("cannot start " + builder.command(), e);
    }
  }

  /** Copies the application's output to its log, keeping the last lines and the setup token. */
  private void copy(InputStream output, Path log) {
    try (BufferedReader in =
            new BufferedReader(new InputStreamReader(output, StandardCharsets.UTF_8));
        BufferedWriter out = Files.newBufferedWriter(log, StandardCharsets.UTF_8)) {
      for (String line = in.readLine(); line != null; line = in.readLine()) {
        out.write(line);
        out.newLine();
        out.flush();
        remember(line);
      }
    } catch (IOException e) {
      remember("(output unreadable: " + e.getMessage() + ")");
    }
  }

  private void remember(String line) {
    Matcher token = SETUP_TOKEN.matcher(line);

    if (token.find()) {
      setupToken.complete(token.group(1));
    }

    synchronized (lastLines) {
      lastLines.addLast(line);

      if (lastLines.size() > LAST_LINES) {
        lastLines.removeFirst();
      }
    }
  }

  /** Ready once {@code GET /api/setup} answers 200. */
  private void awaitReady() {
    Instant deadline = Instant.now().plus(START_TIME);
    HttpRequest setup = HttpRequest.newBuilder(URI.create(baseUrl + "/api/setup")).build();

    while (!answers(setup)) {
      if (!process.isAlive()) {
        throw failure("ended with exit code " + process.exitValue() + " before it was ready");
      }

      if (Instant.now().isAfter(deadline)) {
        throw failure("was not ready within " + START_TIME.toSeconds() + " s");
      }

      pause();
    }
  }

  private boolean answers(HttpRequest request) {
    try {
      return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
    } catch (IOException e) {
      return false;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private static void pause() {
    try {
      Thread.sleep(250);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private IllegalStateException failure(String what) {
    String lines;

    synchronized (lastLines) {
      lines = String.join("\n", lastLines);
    }

    return new IllegalStateException("The application " + what + "; its last lines:\n" + lines);
  }
}
