package com.ratchetrelay.ui.cluster;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import com.ratchetrelay.ui.cert.CertificateBody;
import com.ratchetrelay.ui.cert.CertificateUpload;
import com.ratchetrelay.ui.cert.CertificateView;
import com.ratchetrelay.ui.cert.UserCertificate;
import com.ratchetrelay.ui.cert.UserCertificates;
import com.ratchetrelay.ui.rights.MeResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cluster entries: every active user lists and reads them (with their own certificate's state); a
 * UI admin adds one ({@code POST}, with their certificate proving admin on {@code *} there); a user
 * proven admin on {@code *} there changes or removes it.
 */
@RestController
@RequestMapping("/api/clusters")
public class ClusterController {

    private final Clusters clusters;
    private final UserCertificates certificates;
    private final Clock clock;

    ClusterController(Clusters clusters, UserCertificates certificates, Clock clock) {
        this.clusters = clusters;
        this.certificates = certificates;
        this.clock = clock;
    }

    @GetMapping
    List<ClusterListItem> list() {
        Map<Long, UserCertificate> own = new HashMap<>();

        for (UserCertificate c : certificates.forUser(userId())) {
            own.put(c.clusterId(), c);
        }

        Instant now = clock.instant();
        List<ClusterListItem> out = new ArrayList<>();

        for (Cluster c : clusters.list()) {
            UserCertificate mine = own.get(c.id());
            out.add(
                    new ClusterListItem(
                            c.id(),
                            c.name(),
                            c.mode().id(),
                            mine == null
                                    ? null
                                    : new CertificateState(
                                            mine.info().spiffeId(),
                                            mine.info().notAfter(),
                                            !mine.info().notAfter().isAfter(now))));
        }

        return out;
    }

    @PostMapping
    ResponseEntity<CreatedResponse> create(
            @RequestBody ClusterRequest body, HttpServletRequest request) {
        ClusterCreated created =
                clusters.create(
                        userId(),
                        request.getSession().getId(),
                        body.clusterMode(),
                        body.definition(),
                        body.upload());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        new CreatedResponse(
                                ClusterView.of(created.cluster()),
                                CertificateView.of(created.certificate().certificate()),
                                MeResponse.of(created.certificate().rights())));
    }

    @GetMapping("/{id}")
    ClusterView get(@PathVariable long id) {
        return ClusterView.of(clusters.get(id));
    }

    @PutMapping("/{id}")
    ClusterView update(
            @PathVariable long id, @RequestBody ClusterRequest body, HttpServletRequest request) {
        return ClusterView.of(
                clusters.update(userId(), request.getSession().getId(), id, body.definition()));
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable long id, HttpServletRequest request) {
        clusters.delete(userId(), request.getSession().getId(), id);
        return ResponseEntity.noContent().build();
    }

    private static long userId() {
        return SessionUser.current()
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }

    /**
     * A cluster to add or change. {@code mode} and {@code certificate} only when adding.
     *
     * @param name the name
     * @param mode {@code uploaded} (default) or {@code issued}
     * @param nodes {@code host:port}, in order
     * @param serverCa PEM
     * @param serverIdentity a SPIFFE pattern; left out: from the certificate's trust domain (or
     *     kept)
     * @param addressMap advertised address to the one dialled
     * @param certificate the adder's certificate and key
     */
    public record ClusterRequest(
            String name,
            String mode,
            List<String> nodes,
            String serverCa,
            String serverIdentity,
            List<Mapping> addressMap,
            CertificateBody certificate) {

        /**
         * @return the mode; {@code uploaded} when left out
         * @throws RefusedException INVALID
         */
        public ClusterMode clusterMode() {
            try {
                return ClusterMode.fromId(mode == null ? ClusterMode.UPLOADED.id() : mode);
            } catch (IllegalArgumentException e) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID, "mode: uploaded or issued");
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
                for (Mapping m : addressMap) {
                    if (m == null || m.from() == null || m.to() == null) {
                        throw new RefusedException(
                                RefusedException.Reason.INVALID,
                                "addressMap: from and to are needed");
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

    /**
     * One address mapping.
     *
     * @param from the advertised address
     * @param to the address dialled
     */
    public record Mapping(String from, String to) {}

    /**
     * A cluster in the list.
     *
     * @param id the id
     * @param name the name
     * @param mode {@code uploaded} or {@code issued}
     * @param certificate the caller's certificate there, null for none
     */
    record ClusterListItem(long id, String name, String mode, CertificateState certificate) {}

    /**
     * The caller's certificate, in the list.
     *
     * @param spiffeId the principal
     * @param notAfter end of validity
     * @param expired whether it has expired
     */
    record CertificateState(String spiffeId, Instant notAfter, boolean expired) {}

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
    record ClusterView(
            long id,
            String name,
            String mode,
            List<String> nodes,
            String serverCa,
            String serverIdentity,
            List<Mapping> addressMap,
            Long createdBy,
            Instant createdAt,
            Instant updatedAt) {

        static ClusterView of(Cluster c) {
            List<Mapping> map = new ArrayList<>();

            for (AddressMapping m : c.addressMap()) {
                map.add(new Mapping(m.from(), m.to()));
            }

            return new ClusterView(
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

    /**
     * A cluster just added.
     *
     * @param cluster the cluster
     * @param certificate the adder's certificate
     * @param me the adder's rights there
     */
    record CreatedResponse(ClusterView cluster, CertificateView certificate, MeResponse me) {}
}
