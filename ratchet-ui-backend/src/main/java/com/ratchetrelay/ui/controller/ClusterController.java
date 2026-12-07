package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.certificate.CertificateResponse;
import com.ratchetrelay.ui.dto.certificate.CertificateStateResponse;
import com.ratchetrelay.ui.dto.cluster.ClusterCreatedResponse;
import com.ratchetrelay.ui.dto.cluster.ClusterListItemResponse;
import com.ratchetrelay.ui.dto.cluster.ClusterRequest;
import com.ratchetrelay.ui.dto.cluster.ClusterResponse;
import com.ratchetrelay.ui.dto.cluster.MeResponse;
import com.ratchetrelay.ui.dto.issuer.IssuerKeyStoresResponse;
import com.ratchetrelay.ui.dto.issuer.IssuerResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterCreated;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.ClusterService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.SetupService;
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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cluster entries: every active user lists and reads the active ones (with their own certificate's
 * state); UI admins and its creator also see a pending one. A UI admin adds one ({@code POST}: in
 * mode {@code uploaded} with their certificate proving admin on {@code *} there; in mode {@code
 * issued} pending, answered with its issuer's CSR); a user proven admin on {@code *} there changes
 * or removes it, and on a pending one its creator. While the cluster step waits, the first account
 * adds clusters too (it is not a UI admin, so it sees and changes only those it made), and its
 * first proof of admin on {@code *} finishes setup in the same transaction ({@link
 * SetupService#clusterAdded}).
 */
@RestController
@RequestMapping("/api/clusters")
public class ClusterController {

  private final ClusterService clusters;
  private final UserCertificateService certificates;
  private final IssuerService issuers;
  private final SetupService setup;
  private final Clock clock;

  ClusterController(
      ClusterService clusters,
      UserCertificateService certificates,
      IssuerService issuers,
      SetupService setup,
      Clock clock) {
    this.setup = setup;
    this.clusters = clusters;
    this.certificates = certificates;
    this.issuers = issuers;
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

    for (Cluster c : clusters.list(userId(), admin())) {
      UserCertificate mine = own.get(c.id());
      CertificateStateResponse certificate = mine == null ? null : certificateState(mine, now);
      out.add(
          new ClusterListItemResponse(
              c.id(), c.name(), c.mode().id(), c.state().id(), issuer(c, now), certificate));
    }

    return out;
  }

  @PostMapping
  ResponseEntity<ClusterCreatedResponse> create(
      @RequestBody ClusterRequest body, HttpServletRequest request) {
    String sessionId = request.getSession().getId();

    if (body.clusterMode() == ClusterMode.ISSUED) {
      if (body.certificate() != null) {
        throw new RefusedException(
            RefusedException.Reason.INVALID,
            "certificate: a cluster in mode issued takes none; you enroll once its"
                + " issuer is signed");
      }

      Cluster pending =
          clusters.createIssued(userId(), sessionId, body.definition(), body.issuerKeyStore());
      return ResponseEntity.status(HttpStatus.CREATED)
          .body(
              new ClusterCreatedResponse(
                  view(pending),
                  null,
                  null,
                  IssuerResponse.of(issuers.status(userId(), admin(), pending.id()))));
    }

    if (body.keyStore() != null) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "keyStore: for a cluster in mode issued only");
    }

    long userId = userId();
    ClusterCreated created =
        clusters.create(
            userId,
            sessionId,
            body.clusterMode(),
            body.definition(),
            body.upload(),
            saved -> setup.clusterAdded(userId, saved));
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            new ClusterCreatedResponse(
                view(created.cluster()),
                CertificateResponse.of(created.certificate().certificate()),
                MeResponse.of(created.certificate().rights()),
                null));
  }

  /**
   * Where a new issuer key may be kept: for the page that adds a cluster in mode {@code issued} (UI
   * admins, and the first account in the cluster step).
   */
  @GetMapping("/issuer-key-stores")
  IssuerKeyStoresResponse keyStores() {
    List<String> stores = new ArrayList<>();

    for (IssuerKeyStore s : issuers.keyStores()) {
      stores.add(s.id());
    }

    return new IssuerKeyStoresResponse(stores);
  }

  @GetMapping("/{id}")
  ClusterResponse get(@PathVariable long id) {
    return view(clusters.get(userId(), admin(), id));
  }

  @PutMapping("/{id}")
  ClusterResponse update(
      @PathVariable long id, @RequestBody ClusterRequest body, HttpServletRequest request) {
    return view(
        clusters.update(userId(), request.getSession().getId(), admin(), id, body.definition()));
  }

  @DeleteMapping("/{id}")
  ResponseEntity<Void> delete(@PathVariable long id, HttpServletRequest request) {
    clusters.delete(userId(), request.getSession().getId(), admin(), id);
    return ResponseEntity.noContent().build();
  }

  private ClusterResponse view(Cluster c) {
    return ClusterResponse.of(c, issuer(c, clock.instant()));
  }

  private ClusterResponse.IssuerSummary issuer(Cluster c, Instant now) {
    if (c.mode() != ClusterMode.ISSUED) {
      return null;
    }

    return ClusterResponse.IssuerSummary.of(c, issuers.active(c.id()).orElse(null), now);
  }

  private static boolean admin() {
    return Sessions.has(SecurityContextHolder.getContext().getAuthentication(), Authorities.ADMIN);
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(
            () -> new RefusedException(RefusedException.Reason.STATE, "a signed-in user is needed"))
        .id();
  }

  private static CertificateStateResponse certificateState(UserCertificate mine, Instant now) {
    Instant notAfter = mine.info().notAfter();
    return new CertificateStateResponse(mine.info().spiffeId(), notAfter, !notAfter.isAfter(now));
  }
}
