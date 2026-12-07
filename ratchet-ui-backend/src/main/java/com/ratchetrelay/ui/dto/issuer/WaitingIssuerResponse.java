package com.ratchetrelay.ui.dto.issuer;

import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.support.IssuerChains;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A key and CSR waiting for the operator's signed chain, with what to do with them.
 *
 * @param csr the certificate request, PEM
 * @param csrFile the name to save it under
 * @param command the command to run on a node of the cluster
 * @param chainFile the file it writes, to upload
 * @param notice what the operator signs, said plainly
 * @param publicKeySha256 the SHA-256 of the key's public key, hex
 * @param createdAt when the key was made
 * @param keyStore where the key is kept, {@code database} or {@code pkcs11}
 * @param keyRef its label on the PKCS#11 token; null in the database
 */
public record WaitingIssuerResponse(
    String csr,
    String csrFile,
    String command,
    String chainFile,
    String notice,
    String publicKeySha256,
    Instant createdAt,
    String keyStore,
    @Nullable String keyRef) {

  /**
   * @param cluster the cluster
   * @param i its waiting issuer
   * @return the response
   */
  public static WaitingIssuerResponse of(Cluster cluster, Issuer i) {
    String base = IssuerChains.fileBase(cluster);
    return new WaitingIssuerResponse(
        i.csr(),
        base + ".csr",
        IssuerChains.command(cluster),
        base + "-chain.pem",
        IssuerChains.notice(cluster),
        i.publicKeySha256(),
        i.createdAt(),
        i.keyStore().id(),
        i.keyRef().orElse(null));
  }
}
