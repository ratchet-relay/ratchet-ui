package com.ratchetrelay.ui.e2e.support;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.admin.AclChange;
import com.ratchetrelay.client.admin.Acls;
import com.ratchetrelay.client.admin.TopicOptions;
import com.ratchetrelay.client.messaging.Message;
import com.ratchetrelay.client.messaging.MessageId;
import com.ratchetrelay.client.messaging.Session;
import com.ratchetrelay.test.LocalRrd;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * What the operator of a {@link LocalRrd} server does outside the UI: makes topics and grants
 * rights as the server's bootstrap admin, makes a client certificate under the server's client CA
 * with {@code openssl} (as {@link LocalRrd} makes its own), and signs an intermediate CA's CSR with
 * {@code rr_certgen intermediate} and that CA, as the backend's {@code IssuerIT} does. The tools
 * are {@code -Dratchet.openssl} (else {@code openssl}) and {@code -Dratchet.certgen}, or {@code
 * build/tools/rr_certgen} under {@code -Dratchet.server}.
 */
public final class Operator {

  private static final String CHAIN_SUFFIX = "-chain.pem";

  private Operator() {}

  /** A client certificate and its key, PEM files. */
  public record ClientCertificate(Path certificate, Path key) {}

  /**
   * Grants every action on {@code *} to a principal, as the server's bootstrap admin.
   *
   * @param rrd the server
   * @param principal the SPIFFE ID
   */
  public static void grantAdmin(LocalRrd rrd, String principal) {
    grant(rrd, principal, "*", AclAction.values());
  }

  /**
   * Grants actions on a topic pattern to a principal, as the server's bootstrap admin.
   *
   * @param rrd the server
   * @param principal the SPIFFE ID
   * @param topic the topic pattern
   * @param actions the actions
   */
  public static void grant(LocalRrd rrd, String principal, String topic, AclAction... actions) {
    try (RatchetClient admin = admin(rrd)) {
      Acls acls = admin.admin().acls();
      acls.change(AclChange.from(acls.list()).grant(principal, topic, actions));
    }
  }

  /**
   * Makes a topic with the server's defaults, as the server's bootstrap admin, and publishes one
   * message to it when one is given.
   *
   * @param rrd the server
   * @param name the topic's name
   * @param message the message's value as UTF-8 text, or null for none
   */
  public static void topic(LocalRrd rrd, String name, String message) {
    try (RatchetClient admin = admin(rrd)) {
      admin.admin().topics().create(name, TopicOptions.defaults());

      if (message == null) {
        return;
      }

      try (Session s = admin.openSession()) {
        s.begin();
        s.publish(name, Message.of(MessageId.random(), message.getBytes(StandardCharsets.UTF_8)));
        s.commit();
      }
    }
  }

  /**
   * Makes a client certificate for a SPIFFE ID under the server's client CA, valid for a day: an EC
   * P-256 key (PKCS#8) and a leaf for {@code clientAuth}, as {@link LocalRrd} makes its own.
   *
   * @param rrd the server, whose client CA signs
   * @param spiffeId the certificate's SPIFFE ID
   * @param dir the directory to write the files in
   * @return the certificate and key files
   */
  public static ClientCertificate clientCertificate(LocalRrd rrd, String spiffeId, Path dir) {
    Path key = dir.resolve("client.key");
    Path csr = dir.resolve("client.csr");
    Path extensions = dir.resolve("client.ext");
    Path certificate = dir.resolve("client.crt");
    write(extensions, leafExtensions(spiffeId));
    openssl(dir, "genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out {}", key);
    openssl(dir, "req -new -key {} -subj /CN=e2e-client -out {}", key, csr);
    Path ca = rrd.file("tls/clients-ca.pem");
    Path caKey = rrd.file("ca/clients-ca.key");
    long serial = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    String sign =
        "x509 -req -sha256 -in {} -CA {} -CAkey {} -set_serial {} -days 1 -extfile {} -out {}";
    openssl(dir, sign, csr, ca, caKey, serial, extensions, certificate);
    return new ClientCertificate(certificate, key);
  }

  /**
   * Runs {@code openssl} with the arguments of a template split at spaces, each {@code {}} taking
   * the next value whole (a path with a space stays one argument).
   */
  private static void openssl(Path dir, String template, Object... values) {
    List<String> command = new ArrayList<>();
    command.add(System.getProperty("ratchet.openssl", "openssl"));
    int next = 0;

    for (String part : template.split(" ")) {
      command.add(part.equals("{}") ? String.valueOf(values[next++]) : part);
    }

    run(command, dir);
  }

  private static String leafExtensions(String spiffeId) {
    return """
    basicConstraints = critical, CA:FALSE
    keyUsage = critical, digitalSignature
    extendedKeyUsage = clientAuth
    subjectAltName = URI:%s
    """
        .formatted(spiffeId);
  }

  private static RatchetClient admin(LocalRrd rrd) {
    return RatchetClient.builder().node(rrd.address().toString()).tls(rrd.clientTls()).build();
  }

  /**
   * @param dir a directory to run the tool in
   * @return whether {@code rr_certgen} signs intermediates (server {@code 8f60c54} or later)
   */
  public static boolean signsIntermediates(Path dir) {
    return run(List.of(certgen(), "--help"), dir).contains("intermediate --csr");
  }

  /**
   * Signs a CSR as the operator does on a node: runs the command the UI gives, with the CSR saved
   * beside it, adding the server's client CA, a node's config and a one-day lifetime.
   *
   * @param rrd the server, whose client CA signs
   * @param command the command the UI shows, starting {@code rr_certgen intermediate}
   * @param dir the directory holding the CSR, where the chain is written
   * @return the chain file the tool wrote
   */
  public static Path sign(LocalRrd rrd, String command, Path dir) {
    Path conf = dir.resolve("rr.conf");
    write(conf, "[server]\npeer_tls_ca = " + rrd.file("tls/nodes-ca.pem") + "\n");
    List<String> line = new ArrayList<>(Arrays.asList(command.trim().split(" ")));
    line.set(0, certgen());
    line.add("--ca-cert=" + rrd.file("tls/clients-ca.pem"));
    line.add("--ca-key=" + rrd.file("ca/clients-ca.key"));
    line.add("--config=" + conf);
    line.add("--days=1");
    line.add("--out-dir=" + dir);
    run(line, dir);
    return chainIn(dir);
  }

  private static String certgen() {
    String path = System.getProperty("ratchet.certgen", "");

    if (path.isEmpty()) {
      path = Path.of(System.getProperty("ratchet.server", ""), "build/tools/rr_certgen").toString();
    }

    return new File(path).getAbsolutePath();
  }

  private static String run(List<String> command, Path dir) {
    try {
      Process p =
          new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
      String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

      if (!p.waitFor(30, TimeUnit.SECONDS)) {
        p.destroyForcibly();
        throw new IllegalStateException(command + " did not finish");
      }

      if (p.exitValue() != 0 && !command.contains("--help")) {
        throw new IllegalStateException(command + " failed: " + out);
      }

      return out;
    } catch (IOException e) {
      throw new UncheckedIOException("cannot run " + command, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted running " + command, e);
    }
  }

  /** The one chain file the tool wrote in a directory. */
  private static Path chainIn(Path dir) {
    try (Stream<Path> files = Files.list(dir)) {
      List<Path> chains =
          files.filter(f -> f.getFileName().toString().endsWith(CHAIN_SUFFIX)).toList();

      if (chains.size() != 1) {
        throw new IllegalStateException("expected one chain in " + dir + ", found " + chains);
      }

      return chains.get(0);
    } catch (IOException e) {
      throw new UncheckedIOException("cannot list " + dir, e);
    }
  }

  private static void write(Path file, String text) {
    try {
      Files.writeString(file, text);
    } catch (IOException e) {
      throw new UncheckedIOException("cannot write " + file, e);
    }
  }
}
