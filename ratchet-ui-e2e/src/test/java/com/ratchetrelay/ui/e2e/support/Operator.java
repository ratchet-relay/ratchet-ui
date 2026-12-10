package com.ratchetrelay.ui.e2e.support;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.admin.AclChange;
import com.ratchetrelay.client.admin.Acls;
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
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * What the operator of a {@link LocalRrd} server does outside the UI: grants rights as the server's
 * bootstrap admin, and signs an intermediate CA's CSR with {@code rr_certgen intermediate} and the
 * server's client CA, as the backend's {@code IssuerIT} does. The tool is {@code
 * -Dratchet.certgen}, or {@code build/tools/rr_certgen} under {@code -Dratchet.server}.
 */
public final class Operator {

  private static final String CHAIN_SUFFIX = "-chain.pem";

  private Operator() {}

  /**
   * Grants every action on {@code *} to a principal, as the server's bootstrap admin.
   *
   * @param rrd the server
   * @param principal the SPIFFE ID
   */
  public static void grantAdmin(LocalRrd rrd, String principal) {
    try (RatchetClient admin =
        RatchetClient.builder().node(rrd.address().toString()).tls(rrd.clientTls()).build()) {
      Acls acls = admin.admin().acls();
      acls.change(AclChange.from(acls.list()).grant(principal, "*", AclAction.values()));
    }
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
