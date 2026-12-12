package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.event.AdminProofChangedEvent;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.banner.AdminLoss;
import com.ratchetrelay.ui.model.banner.AdminLostBanner;
import com.ratchetrelay.ui.model.banner.AdminLostCause;
import com.ratchetrelay.ui.model.banner.Banner;
import com.ratchetrelay.ui.model.banner.BannerKind;
import com.ratchetrelay.ui.model.banner.RecoveryBanner;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.model.recovery.RecoveryRun;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.repository.AdminLossRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.RecoveryRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.BannerService;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.support.AccessTimes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.context.event.EventListener;

/**
 * The {@link BannerService}: the active issuers ending before now plus {@code issuer.banner-days},
 * read with the settings at each call. {@code canAct}: a stored proof of admin on {@code *} there
 * within {@code admin.proof-hours} (as the UI admin check), or the creator of a pending cluster.
 * The recovery runs from {@code recovery_run} and {@code recovery_seen}, but the one running here.
 * A lost UI admin: {@code admin_lost}, written here when a proof flips to no admin and the user has
 * no other valid proof, and the stored proofs.
 */
public final class BannerServiceImpl implements BannerService {

  private final IssuerRepository issuers;
  private final ClusterRepository clusters;
  private final UserCertRepository certificates;
  private final AccessSettingService settings;
  private final RecoveryRepository runs;
  private final RecoveryService recovery;
  private final UserRepository users;
  private final AdminLossRepository losses;
  private final Clock clock;

  /**
   * @param issuers the issuers
   * @param clusters the cluster entries
   * @param certificates the users' certificates
   * @param settings the banner window and the admin proof's age
   * @param runs the recovery runs and who dismissed them
   * @param recovery the run running here, left out
   * @param users the users (the recovery account's name)
   * @param losses the rights reads that took away a user's UI admin
   * @param clock the clock
   */
  public BannerServiceImpl(
      IssuerRepository issuers,
      ClusterRepository clusters,
      UserCertRepository certificates,
      AccessSettingService settings,
      RecoveryRepository runs,
      RecoveryService recovery,
      UserRepository users,
      AdminLossRepository losses,
      Clock clock) {
    this.issuers = issuers;
    this.clusters = clusters;
    this.certificates = certificates;
    this.settings = settings;
    this.runs = runs;
    this.recovery = recovery;
    this.users = users;
    this.losses = losses;
    this.clock = clock;
  }

  @Override
  public List<RecoveryBanner> recoveryBanners(long userId) {
    Optional<Long> running = recovery.runId();
    List<RecoveryBanner> out = new ArrayList<>();

    for (RecoveryRun run : runs.unseen(userId)) {
      if (running.isPresent() && running.get() == run.id()) {
        continue;
      }

      String claimedBy =
          run.claimedUserId().flatMap(users::find).map(AppUser::displayName).orElse(null);
      out.add(
          new RecoveryBanner(
              run.id(),
              run.startedAt(),
              run.finishedAt().orElse(null),
              claimedBy,
              run.cleared(),
              run.clearedUserIds().size()));
    }

    return out;
  }

  @Override
  public void dismissRecovery(long runId, long userId) {
    if (!runs.markSeen(runId, userId, clock.instant())) {
      throw new RefusedException(RefusedException.Reason.NOT_FOUND, "no recovery run " + runId);
    }
  }

  @Override
  public List<Banner> banners(long userId, boolean admin) {
    Instant now = clock.instant();
    AccessTimes times = settings.current();
    List<Issuer> ending = issuers.activeEndingBefore(now.plus(times.issuerBanner()));
    List<Banner> out = new ArrayList<>();

    if (ending.isEmpty()) {
      return out;
    }

    Set<Long> enrolled = new HashSet<>();

    for (UserCertificate c : certificates.forUser(userId)) {
      enrolled.add(c.clusterId());
    }

    Set<Long> proven = certificates.adminProofClusters(userId, now.minus(times.adminProof()), now);

    for (Issuer i : ending) {
      Optional<Cluster> found = clusters.find(i.clusterId());

      if (found.isEmpty()) {
        continue;
      }

      Cluster cluster = found.get();
      boolean creator = cluster.createdBy().map(c -> c == userId).orElse(false);

      if (!admin && !enrolled.contains(cluster.id()) && !(cluster.isPending() && creator)) {
        continue;
      }

      Instant end = i.notAfter().orElseThrow();
      boolean canAct =
          cluster.isPending()
              ? creator || (admin && cluster.createdBy().isEmpty())
              : proven.contains(cluster.id());
      out.add(
          Banner.builder()
              .kind(end.isAfter(now) ? BannerKind.ISSUER_EXPIRING : BannerKind.ISSUER_EXPIRED)
              .clusterId(cluster.id())
              .clusterName(cluster.name())
              .notAfter(end)
              .daysLeft(Math.max(0, Duration.between(now, end).toDays()))
              .waitingKey(issuers.find(cluster.id(), IssuerState.WAITING).isPresent())
              .canAct(canAct)
              .build());
    }

    return out;
  }

  @Override
  public List<AdminLostBanner> adminLostBanners(long userId) {
    Instant now = clock.instant();
    Duration proof = settings.current().adminProof();
    List<UserCertificate> mine = certificates.forUser(userId);
    List<AdminLostBanner> out = new ArrayList<>();
    Optional<AdminLoss> loss = losses.find(userId);

    if (loss.isPresent() && provenSince(mine, loss.get().checkedAt())) {
      losses.delete(userId);
    } else if (loss.isPresent()) {
      clusters.find(loss.get().clusterId()).ifPresent(c -> out.add(dropped(loss.get(), c, proof)));
    }

    Instant since = now.minus(proof);
    Optional<UserCertificate> newest =
        mine.stream()
            .filter(c -> c.adminAll() && c.info().notAfter().isAfter(now))
            .filter(c -> c.rightsCheckedAt().map(at -> at.isBefore(since)).orElse(false))
            .max(Comparator.comparing(c -> c.rightsCheckedAt().orElseThrow()));

    if (newest.isPresent()) {
      clusters
          .find(newest.get().clusterId())
          .ifPresent(c -> out.add(stale(newest.get(), c, proof)));
    }

    return out;
  }

  @Override
  public void dismissAdminLost(long userId) {
    losses.delete(userId);
  }

  /**
   * Keeps a loss of UI admin for the banner: a proof flipped to no admin and the user has no other
   * valid proof. A proof that flipped to admin deletes it.
   *
   * @param event a proof that flipped
   */
  @EventListener
  public void adminProofChanged(AdminProofChangedEvent event) {
    Rights rights = event.rights();

    if (rights.admin()) {
      losses.delete(event.userId());
      return;
    }

    Instant now = clock.instant();
    Instant since = now.minus(settings.current().adminProof());

    if (!certificates.hasAdminProof(event.userId(), since, now)) {
      losses.record(
          AdminLoss.builder(event.userId(), rights.clusterId())
              .principal(rights.principal())
              .checkedAt(rights.checkedAt())
              .rightsKnown(rights.rightsKnown())
              .bootstrapOnly(rights.bootstrapOnly())
              .build());
    }
  }

  /** Whether a certificate of the user proved admin on {@code *} after the given time. */
  private static boolean provenSince(List<UserCertificate> mine, Instant at) {
    return mine.stream()
        .anyMatch(c -> c.adminAll() && c.rightsCheckedAt().map(at::isBefore).orElse(false));
  }

  private static AdminLostBanner dropped(AdminLoss loss, Cluster cluster, Duration proof) {
    return AdminLostBanner.builder(AdminLostCause.DROPPED)
        .cluster(cluster.id(), cluster.name())
        .principal(loss.principal())
        .checkedAt(loss.checkedAt())
        .rightsKnown(loss.rightsKnown())
        .bootstrapOnly(loss.bootstrapOnly())
        .proofHours(proof.toHours())
        .build();
  }

  private static AdminLostBanner stale(UserCertificate proven, Cluster cluster, Duration proof) {
    return AdminLostBanner.builder(AdminLostCause.STALE)
        .cluster(cluster.id(), cluster.name())
        .principal(proven.info().spiffeId())
        .checkedAt(proven.rightsCheckedAt().orElseThrow())
        .proofHours(proof.toHours())
        .build();
  }
}
