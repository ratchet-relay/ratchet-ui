package com.ratchetrelay.ui.e2e.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The PostgreSQL of the browser tests: one container of {@code postgres:14-alpine} (the oldest
 * version the UI supports) per test JVM, started at first use and removed by Testcontainers when
 * the JVM ends. Each test class gets a database of its own ({@link #newDatabase()}): one
 * installation each.
 */
public final class E2ePostgres {

  private static final DockerImageName IMAGE = DockerImageName.parse("postgres:14-alpine");

  private static final String NO_DOCKER =
      """
      The browser tests need Docker (Testcontainers runs their PostgreSQL), and none was found. \
      With Colima: DOCKER_HOST=unix://$HOME/.colima/default/docker.sock and \
      TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock (README, "Browser tests"). \
      To build without them: -DskipE2e.\
      """;

  private static final AtomicInteger DATABASES = new AtomicInteger();

  private static PostgreSQLContainer container;

  private E2ePostgres() {}

  /**
   * Makes a new, empty database.
   *
   * @return where it is and how to sign in to it
   */
  public static Database newDatabase() {
    PostgreSQLContainer server = container();
    String name = "e2e_" + DATABASES.incrementAndGet();
    String user = server.getUsername();
    String password = server.getPassword();

    try (Connection c = DriverManager.getConnection(server.getJdbcUrl(), user, password);
        Statement s = c.createStatement()) {
      s.execute("CREATE DATABASE " + name);
    } catch (SQLException e) {
      throw new IllegalStateException("cannot make the test database " + name, e);
    }

    String address =
        server.getHost() + ":" + server.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT);
    return new Database("jdbc:postgresql://" + address + "/" + name, user, password);
  }

  private static synchronized PostgreSQLContainer container() {
    if (container == null) {
      if (!DockerClientFactory.instance().isDockerAvailable()) {
        throw new IllegalStateException(NO_DOCKER);
      }

      PostgreSQLContainer started = new PostgreSQLContainer(IMAGE);
      started.start();
      container = started;
    }

    return container;
  }

  /** A database of the test container, as the application under test reaches it. */
  public static final class Database {

    private final String url;
    private final String username;
    private final String password;

    private Database(String url, String username, String password) {
      this.url = url;
      this.username = username;
      this.password = password;
    }

    /**
     * @return its JDBC URL
     */
    public String url() {
      return url;
    }

    /**
     * @return the user, who owns the database
     */
    public String username() {
      return username;
    }

    /**
     * @return that user's password
     */
    public String password() {
      return password;
    }
  }
}
