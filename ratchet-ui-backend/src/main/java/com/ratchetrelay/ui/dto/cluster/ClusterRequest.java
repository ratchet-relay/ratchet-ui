package com.ratchetrelay.ui.dto.cluster;

import com.ratchetrelay.ui.dto.certificate.CertificateRequest;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.cluster.AddressMapping;
import com.ratchetrelay.ui.model.cluster.ClusterDefinition;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import java.util.ArrayList;
import java.util.List;

/**
 * A cluster to add or change. {@code mode} and {@code certificate} only when adding.
 *
 * @param name the name
 * @param mode {@code uploaded} (default) or {@code issued}
 * @param nodes {@code host:port}, in order
 * @param serverCa PEM
 * @param serverIdentity a SPIFFE pattern; left out: from the certificate's trust domain (or kept)
 * @param addressMap advertised address to the one dialled
 * @param certificate the adder's certificate and key
 */
public record ClusterRequest(
        String name,
        String mode,
        List<String> nodes,
        String serverCa,
        String serverIdentity,
        List<AddressMappingRequest> addressMap,
        CertificateRequest certificate) {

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
                .addressMap(map)
                .build();
    }

    @Override
    public String toString() {
        return "ClusterRequest{" + name + "}";
    }
}
