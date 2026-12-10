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
import com.ratchetrelay.ui.service.UserService;
import com.ratchetrelay.ui.support.SpiffeIds;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * or removes it, and on a pending one its creator. While the first cluster waits, the first account
 * adds clusters too (it is not a UI admin, so it sees and changes only those it made), and its
 * first proof of admin on {@code *} finishes setup in the same transaction ({@link
 * SetupService#clusterAdded}).
 */
@RestController
@RequestMapping("/api/clusters")
@Tag(
    name = "Clusters",
    description = "Cluster entries: list, add (mode `uploaded` or `issued`), read, change, remove.")
public class ClusterController {

  private final ClusterService clusters;
  private final UserCertificateService certificates;
  private final IssuerService issuers;
  private final SetupService setup;
  private final UserService users;
  private final Clock clock;

  ClusterController(
      ClusterService clusters,
      UserCertificateService certificates,
      IssuerService issuers,
      SetupService setup,
      UserService users,
      Clock clock) {
    this.setup = setup;
    this.users = users;
    this.clusters = clusters;
    this.certificates = certificates;
    this.issuers = issuers;
    this.clock = clock;
  }

  @GetMapping
  @Operation(
      summary = "The clusters",
      description =
          "Active ones, with the user's own certificate state, the trust domain and who added "
              + "each; UI admins and the creator also see pending ones.")
  @ApiResponse(responseCode = "200", description = "The clusters.")
  List<ClusterListItemResponse> list() {
    Map<Long, UserCertificate> own = new HashMap<>();

    for (UserCertificate c : certificates.forUser(userId())) {
      own.put(c.clusterId(), c);
    }

    List<Cluster> listed = clusters.list(userId(), admin());
    Set<Long> creators = new HashSet<>();

    for (Cluster c : listed) {
      c.createdBy().ifPresent(creators::add);
    }

    Map<Long, String> names = users.displayNames(creators);
    Instant now = clock.instant();
    List<ClusterListItemResponse> out = new ArrayList<>();

    for (Cluster c : listed) {
      out.add(listItem(c, names, own.get(c.id()), now));
    }

    return out;
  }

  @PostMapping
  @Operation(
      summary = "Add a cluster",
      description =
          "Mode `uploaded`: with the user's certificate, which must prove admin on `*` "
              + "there. Mode `issued`: pending, answered with its issuer's CSR.")
  @ApiResponse(
      responseCode = "201",
      description = "Added.",
      content = @Content(schema = @Schema(implementation = ClusterCreatedResponse.class)))
  @ApiResponse(
      responseCode = "400",
      description =
          "`invalid`, and the certificate checks of an upload (`certificateInvalid`, "
              + "`keyMismatch`, ...), `keyStoreUnavailable`.")
  @ApiResponse(
      responseCode = "403",
      description = "`notAdmin`: the certificate is not admin on `*`; or not a UI admin.")
  @ApiResponse(responseCode = "409", description = "`exists`: a cluster by that name.")
  @ClusterCallResponses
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
  @Operation(summary = "Where a new issuer key may be kept")
  @ApiResponse(responseCode = "200", description = "The key stores.")
  IssuerKeyStoresResponse keyStores() {
    List<String> stores = new ArrayList<>();

    for (IssuerKeyStore s : issuers.keyStores()) {
      stores.add(s.id());
    }

    return new IssuerKeyStoresResponse(stores);
  }

  @GetMapping("/{id}")
  @Operation(summary = "One cluster")
  @ApiResponse(responseCode = "200", description = "The cluster.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster.")
  ClusterResponse get(@PathVariable long id) {
    return view(clusters.get(userId(), admin(), id));
  }

  @PutMapping("/{id}")
  @Operation(
      summary = "Change a cluster",
      description = "Needs a proof of admin on `*` there, or the pending cluster's creator.")
  @ApiResponse(responseCode = "200", description = "Changed.")
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(responseCode = "403", description = "`notAdmin`.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`exists`: a cluster by that name; `clusterPending`; `state`: on a pending cluster"
              + " whose chain is signed, a trust domain outside the chain's name constraint.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  ClusterResponse update(
      @PathVariable long id, @RequestBody ClusterRequest body, HttpServletRequest request) {
    return view(
        clusters.update(userId(), request.getSession().getId(), admin(), id, body.definition()));
  }

  @DeleteMapping("/{id}")
  @Operation(
      summary = "Remove a cluster",
      description = "Needs a proof of admin on `*` there, or the pending cluster's creator.")
  @ApiResponse(responseCode = "204", description = "Removed.")
  @ApiResponse(responseCode = "403", description = "`notAdmin`.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster.")
  @ApiResponse(responseCode = "409", description = "`clusterPending`.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  ResponseEntity<Void> delete(@PathVariable long id, HttpServletRequest request) {
    clusters.delete(userId(), request.getSession().getId(), admin(), id);
    return ResponseEntity.noContent().build();
  }

  private ClusterListItemResponse listItem(
      Cluster c, Map<Long, String> names, UserCertificate mine, Instant now) {
    String addedBy = c.createdBy().map(names::get).orElse(null);
    CertificateStateResponse certificate = mine == null ? null : certificateState(mine, now);
    return new ClusterListItemResponse(
        c.id(),
        c.name(),
        c.mode().id(),
        c.state().id(),
        SpiffeIds.trustDomain(c.serverIdentity()),
        addedBy,
        c.createdAt(),
        issuer(c, now),
        certificate);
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
        .orElseThrow(() ->
            new RefusedException(
                RefusedException.Reason.NOT_SIGNED_IN, "a signed-in user is needed"))
        .id();
  }

  private static CertificateStateResponse certificateState(UserCertificate mine, Instant now) {
    Instant notAfter = mine.info().notAfter();
    return new CertificateStateResponse(mine.info().spiffeId(), notAfter, !notAfter.isAfter(now));
  }
}
