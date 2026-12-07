package com.ratchetrelay.ui.dto.cluster;

import com.ratchetrelay.ui.dto.certificate.CertificateRequest;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.cluster.AddressMapping;
import com.ratchetrelay.ui.model.cluster.ClusterDefinition;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A cluster to add or change. {@code mode} and {@code certificate} only when adding; no {@code
 * certificate} for mode {@code issued}, and {@code keyStore} for mode {@code issued} only.
 *
 * @param name the name
 * @param mode {@code uploaded} (default) or {@code issued}
 * @param nodes {@code host:port}, in order
 * @param serverCa PEM
 * @param serverIdentity a SPIFFE pattern; left out: from {@code trustDomain}, else from the
 *     certificate's trust domain (or kept)
 * @param trustDomain the trust domain of the cluster's IDs (optional; for mode {@code issued} it
 *     goes into the operator's command as {@code --domain})
 * @param addressMap advertised address to the one dialled
 * @param certificate the adder's certificate and key (mode {@code uploaded} only)
 * @param keyStore where the issuer key is kept, {@code database} (default) or {@code pkcs11} (mode
 *     {@code issued} only)
 */
public record ClusterRequest(
    String name,
    @Nullable String mode,
    List<String> nodes,
    String serverCa,
    @Nullable String serverIdentity,
    @Nullable String trustDomain,
    @Nullable List<AddressMappingRequest> addressMap,
    @Nullable CertificateRequest certificate,
    @Nullable String keyStore) {

  /**
   * @return the mode; {@code uploaded} when left out
   * @throws RefusedException INVALID
   */
  public ClusterMode clusterMode() {
    try {
      return ClusterMode.fromId(mode == null ? ClusterMode.UPLOADED.id() : mode);
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, "mode: uploaded or issued");
    }
  }

  /**
   * @return where the issuer key is kept; {@code database} when left out
   * @throws RefusedException INVALID
   */
  public IssuerKeyStore issuerKeyStore() {
    try {
      return keyStore == null ? IssuerKeyStore.DATABASE : IssuerKeyStore.fromId(keyStore);
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, "keyStore: database or pkcs11");
    }
  }

  /**
   * @return the adder's certificate and key
   * @throws RefusedException INVALID when left out
   */
  public CertificateUpload upload() {
    if (certificate == null) {
      throw new RefusedException(
          RefusedException.Reason.INVALID,
          "certificate: your certificate for the cluster is needed");
    }

    return certificate.toUpload();
  }

  /**
   * @return the definition
   * @throws RefusedException INVALID for a bad address map
   */
  public ClusterDefinition definition() {
    List<AddressMapping> map = new ArrayList<>();

    if (addressMap != null) {
      for (AddressMappingRequest m : addressMap) {
        if (m == null || m.from() == null || m.to() == null) {
          throw new RefusedException(
              RefusedException.Reason.INVALID, "addressMap: from and to are needed");
        }

        map.add(new AddressMapping(m.from(), m.to()));
      }
    }

    return ClusterDefinition.builder()
        .name(name == null ? "" : name)
        .nodes(nodes == null ? List.of() : nodes)
        .serverCa(serverCa == null ? "" : serverCa)
        .serverIdentity(serverIdentity)
        .trustDomain(trustDomain)
        .addressMap(map)
        .build();
  }

  @Override
  public String toString() {
    return "ClusterRequest{" + name + "}";
  }
}
