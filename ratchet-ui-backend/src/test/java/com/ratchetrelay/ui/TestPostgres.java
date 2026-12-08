package com.ratchetrelay.ui;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The PostgreSQL server of the tests: one container per test JVM through Testcontainers, of {@code
 * postgres:14-alpine} (the oldest version the UI supports) unless {@code
 * -Dratchet.ui.test.postgres.image} names another; started at first use and removed when the JVM
 * ends. Each installation of the UI under test gets a database of its own ({@link #newDatabase()}).
 * The browser tests (ratchet-ui-e2e) use it too, through the test-jar.
 */
public final class TestPostgres {

  private static final String DEFAULT_IMAGE = "postgres:14-alpine";

  private static final String NO_DOCKER =
      """
      The tests need Docker (Testcontainers runs their PostgreSQL), and none was found. \
      With Colima: DOCKER_HOST=unix://$HOME/.colima/default/docker.sock and \
      TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock (README, "Docker").\
      """;

  private static final AtomicInteger DATABASES = new AtomicInteger();

  private static PostgreSQLContainer container;

  private TestPostgres() {}

  /**
   * Makes a new, empty database.
   *
   * @return its JDBC URL
   */
  public static String newDatabase() {
    PostgreSQLContainer server = container();
    String name =
        "ratchet_ui_test_" + ProcessHandle.current().pid() + "_" + DATABASES.incrementAndGet();

    try (Connection c =
            DriverManager.getConnection(
                server.getJdbcUrl(), server.getUsername(), server.getPassword());
        Statement s = c.createStatement()) {
      s.execute("CREATE DATABASE " + name);
    } catch (SQLException e) {
      throw new IllegalStateException("cannot make the test database " + name, e);
    }

    String port = Integer.toString(server.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT));
    return "jdbc:postgresql://" + server.getHost() + ":" + port + "/" + name;
  }

  /**
   * A JDBC URL for a database that does not exist yet ({@link #createDatabase(String)} makes it).
   *
   * @param name its name (lower case letters, digits and _)
   * @return its URL
   */
  public static String url(String name) {
    PostgreSQLContainer server = container();
    String port = Integer.toString(server.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT));
    return "jdbc:postgresql://" + server.getHost() + ":" + port + "/" + name;
  }

  /**
   * Makes a database by name.
   *
   * @param name its name (lower case letters, digits and _)
   */
  public static void createDatabase(String name) {
    PostgreSQLContainer server = container();

    try (Connection c =
            DriverManager.getConnection(
                server.getJdbcUrl(), server.getUsername(), server.getPassword());
        Statement s = c.createStatement()) {
      s.execute("CREATE DATABASE " + name);
    } catch (SQLException e) {
      throw new IllegalStateException("cannot make the test database " + name, e);
    }
  }

  /**
   * @return the user of every test database, who owns them
   */
  public static String username() {
    return container().getUsername();
  }

  /**
   * @return that user's password
   */
  public static String password() {
    return container().getPassword();
  }

  private static synchronized PostgreSQLContainer container() {
    if (container == null) {
      if (!DockerClientFactory.instance().isDockerAvailable()) {
        throw new IllegalStateException(NO_DOCKER);
      }

      String image = System.getProperty("ratchet.ui.test.postgres.image", DEFAULT_IMAGE);
      PostgreSQLContainer started = new PostgreSQLContainer(DockerImageName.parse(image));
      started.start();
      container = started;
    }

    return container;
  }
}
