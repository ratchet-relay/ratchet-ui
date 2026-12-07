package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.banner.Banner;
import com.ratchetrelay.ui.model.banner.BannerKind;
import com.ratchetrelay.ui.model.banner.RecoveryBanner;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.model.recovery.RecoveryRun;
import com.ratchetrelay.ui.model.user.AppUser;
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
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The {@link BannerService}: the active issuers ending before now plus {@code issuer.banner-days},
 * read with the settings at each call. {@code canAct}: a stored proof of admin on {@code *} there
 * within {@code admin.proof-hours} (as the UI admin check), or the creator of a pending cluster.
 * The recovery runs from {@code recovery_run} and {@code recovery_seen}, but the one running here.
 */
public final class BannerServiceImpl implements BannerService {

  private final IssuerRepository issuers;
  private final ClusterRepository clusters;
  private final UserCertRepository certificates;
  private final AccessSettingService settings;
  private final RecoveryRepository runs;
  private final RecoveryService recovery;
  private final UserRepository users;
  private final Clock clock;

  /**
   * @param issuers the issuers
   * @param clusters the cluster entries
   * @param certificates the users' certificates
   * @param settings the banner window and the admin proof's age
   * @param runs the recovery runs and who dismissed them
   * @param recovery the run running here, left out
   * @param users the users (the recovery account's name)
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
      Clock clock) {
    this.issuers = issuers;
    this.clusters = clusters;
    this.certificates = certificates;
    this.settings = settings;
    this.runs = runs;
    this.recovery = recovery;
    this.users = users;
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
}
