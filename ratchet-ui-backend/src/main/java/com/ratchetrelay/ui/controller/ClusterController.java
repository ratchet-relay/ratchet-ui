package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.certificate.CertificateResponse;
import com.ratchetrelay.ui.dto.certificate.CertificateStateResponse;
import com.ratchetrelay.ui.dto.cluster.ClusterCreatedResponse;
import com.ratchetrelay.ui.dto.cluster.ClusterListItemResponse;
import com.ratchetrelay.ui.dto.cluster.ClusterRequest;
import com.ratchetrelay.ui.dto.cluster.ClusterResponse;
import com.ratchetrelay.ui.dto.cluster.MeResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterCreated;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.ClusterService;
import com.ratchetrelay.ui.service.UserCertificateService;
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

    private final ClusterService clusters;
    private final UserCertificateService certificates;
    private final Clock clock;

    ClusterController(ClusterService clusters, UserCertificateService certificates, Clock clock) {
        this.clusters = clusters;
        this.certificates = certificates;
        this.clock = clock;
    }

    @GetMapping
    List<ClusterListItemResponse> list() {
        Map<Long, UserCertificate> own = new HashMap<>();

        for (UserCertificate c : certificates.forUser(userId())) {
            own.put(c.clusterId(), c);
        }

        Instant now = clock.instant();
        List<ClusterListItemResponse> out = new ArrayList<>();

        for (Cluster c : clusters.list()) {
            UserCertificate mine = own.get(c.id());
            out.add(
                    new ClusterListItemResponse(
                            c.id(),
                            c.name(),
                            c.mode().id(),
                            mine == null
                                    ? null
                                    : new CertificateStateResponse(
                                            mine.info().spiffeId(),
                                            mine.info().notAfter(),
                                            !mine.info().notAfter().isAfter(now))));
        }

        return out;
    }

    @PostMapping
    ResponseEntity<ClusterCreatedResponse> create(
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
                        new ClusterCreatedResponse(
                                ClusterResponse.of(created.cluster()),
                                CertificateResponse.of(created.certificate().certificate()),
                                MeResponse.of(created.certificate().rights())));
    }

    @GetMapping("/{id}")
    ClusterResponse get(@PathVariable long id) {
        return ClusterResponse.of(clusters.get(id));
    }

    @PutMapping("/{id}")
    ClusterResponse update(
            @PathVariable long id, @RequestBody ClusterRequest body, HttpServletRequest request) {
        return ClusterResponse.of(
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
}
