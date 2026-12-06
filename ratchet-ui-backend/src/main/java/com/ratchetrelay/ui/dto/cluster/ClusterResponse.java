package com.ratchetrelay.ui.dto.cluster;

import com.ratchetrelay.ui.model.cluster.AddressMapping;
import com.ratchetrelay.ui.model.cluster.Cluster;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A cluster.
 *
 * @param id the id
 * @param name the name
 * @param mode {@code uploaded} or {@code issued}
 * @param nodes the nodes
 * @param serverCa the server CA, PEM
 * @param serverIdentity the server identity pattern
 * @param addressMap the address map
 * @param createdBy who added it, null once gone
 * @param createdAt when added
 * @param updatedAt when last changed
 */
public record ClusterResponse(
        long id,
        String name,
        String mode,
        List<String> nodes,
        String serverCa,
        String serverIdentity,
        List<AddressMappingRequest> addressMap,
        Long createdBy,
        Instant createdAt,
        Instant updatedAt) {

    public static ClusterResponse of(Cluster c) {
        List<AddressMappingRequest> map = new ArrayList<>();

        for (AddressMapping m : c.addressMap()) {
            map.add(new AddressMappingRequest(m.from(), m.to()));
        }

        return new ClusterResponse(
                c.id(),
                c.name(),
                c.mode().id(),
                c.nodes(),
                c.serverCa(),
                c.serverIdentity(),
                map,
                c.createdBy().orElse(null),
                c.createdAt(),
                c.updatedAt());
    }
}
