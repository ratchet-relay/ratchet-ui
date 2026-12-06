package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.model.banner.Banner;
import com.ratchetrelay.ui.model.banner.BannerKind;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.BannerService;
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
 */
public final class BannerServiceImpl implements BannerService {

    private final IssuerRepository issuers;
    private final ClusterRepository clusters;
    private final UserCertRepository certificates;
    private final AccessSettingService settings;
    private final Clock clock;

    /**
     * @param issuers the issuers
     * @param clusters the cluster entries
     * @param certificates the users' certificates
     * @param settings the banner window and the admin proof's age
     * @param clock the clock
     */
    public BannerServiceImpl(
            IssuerRepository issuers,
            ClusterRepository clusters,
            UserCertRepository certificates,
            AccessSettingService settings,
            Clock clock) {
        this.issuers = issuers;
        this.clusters = clusters;
        this.certificates = certificates;
        this.settings = settings;
        this.clock = clock;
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

        Set<Long> proven =
                certificates.adminProofClusters(userId, now.minus(times.adminProof()), now);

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
            out.add(
                    Banner.builder()
                            .kind(
                                    end.isAfter(now)
                                            ? BannerKind.ISSUER_EXPIRING
                                            : BannerKind.ISSUER_EXPIRED)
                            .clusterId(cluster.id())
                            .clusterName(cluster.name())
                            .notAfter(end)
                            .daysLeft(Math.max(0, Duration.between(now, end).toDays()))
                            .waitingKey(issuers.find(cluster.id(), IssuerState.WAITING).isPresent())
                            .canAct(
                                    cluster.isPending()
                                            ? creator || (admin && cluster.createdBy().isEmpty())
                                            : proven.contains(cluster.id()))
                            .build());
        }

        return out;
    }
}
