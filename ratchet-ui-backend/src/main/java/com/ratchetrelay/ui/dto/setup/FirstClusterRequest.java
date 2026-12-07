package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.dto.certificate.CertificateRequest;
import com.ratchetrelay.ui.dto.cluster.AddressMappingRequest;
import com.ratchetrelay.ui.dto.cluster.ClusterRequest;
import java.util.List;

/**
 * The wizard's cluster step: the first cluster, as {@link ClusterRequest}, and for mode {@code
 * issued} the session certificate lifetime.
 *
 * @param name the name
 * @param mode {@code uploaded} (default) or {@code issued}
 * @param nodes {@code host:port}, in order
 * @param serverCa PEM
 * @param serverIdentity a SPIFFE pattern
 * @param trustDomain the trust domain of the cluster's IDs
 * @param addressMap advertised address to the one dialled
 * @param certificate the first user's certificate and key (mode {@code uploaded} only)
 * @param sessionCertMinutes the session certificates' lifetime in minutes, 5 to 720 (mode {@code
 *     issued}; left out: the value in force); stored as an admin's value of the setting
 */
public record FirstClusterRequest(
        String name,
        String mode,
        List<String> nodes,
        String serverCa,
        String serverIdentity,
        String trustDomain,
        List<AddressMappingRequest> addressMap,
        CertificateRequest certificate,
        Long sessionCertMinutes) {

    /**
     * @return the cluster part
     */
    public ClusterRequest cluster() {
        return new ClusterRequest(
                name, mode, nodes, serverCa, serverIdentity, trustDomain, addressMap, certificate);
    }

    @Override
    public String toString() {
        return "FirstClusterRequest{" + name + "}";
    }
}
