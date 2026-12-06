package com.ratchetrelay.ui.dto.cluster;

import com.ratchetrelay.ui.model.cluster.AddressMapping;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.issuer.Issuer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A cluster.
 *
 * @param id the id
 * @param name the name
 * @param mode {@code uploaded} or {@code issued}
 * @param state {@code active} or {@code pending}
 * @param issuer mode {@code issued}: whether its issuer is signed and in date; null otherwise
 * @param nodes the nodes
 * @param serverCa the server CA, PEM
 * @param serverIdentity the server identity pattern; null on a pending cluster before it is known
 * @param addressMap the address map
 * @param createdBy who added it, null once gone
 * @param createdAt when added
 * @param updatedAt when last changed
 */
public record ClusterResponse(
        long id,
        String name,
        String mode,
        String state,
        IssuerSummary issuer,
        List<String> nodes,
        String serverCa,
        String serverIdentity,
        List<AddressMappingRequest> addressMap,
        Long createdBy,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * The issuer of a cluster in mode {@code issued}, in short.
     *
     * @param ready whether a signed intermediate is in date
     * @param notAfter its end, null when none is signed
     */
    public record IssuerSummary(boolean ready, Instant notAfter) {

        /**
         * @param c the cluster
         * @param active its active issuer, or null
         * @param now now
         * @return the summary; null for a cluster in mode {@code uploaded}
         */
        public static IssuerSummary of(Cluster c, Issuer active, Instant now) {
            if (c.mode() != ClusterMode.ISSUED) {
                return null;
            }

            return active == null
                    ? new IssuerSummary(false, null)
                    : new IssuerSummary(active.isUsable(now), active.notAfter().orElse(null));
        }
    }

    /**
     * @param c the cluster
     * @param issuer its issuer in short, null for mode {@code uploaded}
     * @return the response
     */
    public static ClusterResponse of(Cluster c, IssuerSummary issuer) {
        List<AddressMappingRequest> map = new ArrayList<>();

        for (AddressMapping m : c.addressMap()) {
            map.add(new AddressMappingRequest(m.from(), m.to()));
        }

        return new ClusterResponse(
                c.id(),
                c.name(),
                c.mode().id(),
                c.state().id(),
                issuer,
                c.nodes(),
                c.serverCa(),
                c.serverIdentity().orElse(null),
                map,
                c.createdBy().orElse(null),
                c.createdAt(),
                c.updatedAt());
    }
}
