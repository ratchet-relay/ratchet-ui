package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.model.acl.RightsChange;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.pending.PendingActions;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.PendingService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UserAdminService;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The {@link PendingService}: one count of pending users (admins only), one query of the user's
 * certificates ending within the setting {@code cert.expiry-warning-days} (read at each call), and
 * the session's marks from {@link RightsService}. A mark of a cluster removed meanwhile is left
 * out.
 */
public final class PendingServiceImpl implements PendingService {

    private final UserAdminService users;
    private final UserCertRepository certificates;
    private final ClusterRepository clusters;
    private final RightsService rights;
    private final AccessSettingService settings;
    private final Clock clock;

    /**
     * @param users the users (pending registrations)
     * @param certificates the users' certificates
     * @param clusters the cluster entries (names)
     * @param rights the session's marks
     * @param settings the settings (the warning days)
     * @param clock the clock
     */
    public PendingServiceImpl(
            UserAdminService users,
            UserCertRepository certificates,
            ClusterRepository clusters,
            RightsService rights,
            AccessSettingService settings,
            Clock clock) {
        this.users = users;
        this.certificates = certificates;
        this.clusters = clusters;
        this.rights = rights;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    public PendingActions pending(long userId, String sessionId, boolean admin) {
        Instant now = clock.instant();
        Instant until = now.plus(settings.current().expiryWarning());
        List<PendingActions.ChangedCluster> changed = new ArrayList<>();

        for (RightsChange c : rights.rightsChanged(userId, sessionId)) {
            Optional<Cluster> cluster = clusters.find(c.clusterId());

            if (cluster.isPresent()) {
                changed.add(new PendingActions.ChangedCluster(c, cluster.get().name()));
            }
        }

        PendingActions.Builder b =
                PendingActions.builder(now)
                        .certificates(certificates.expiringFor(userId, until))
                        .rightsChanged(changed);

        if (admin) {
            b.registrations(users.pendingCount());
        }

        return b.build();
    }
}
