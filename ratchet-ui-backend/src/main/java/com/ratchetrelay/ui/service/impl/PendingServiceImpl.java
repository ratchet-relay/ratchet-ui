package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.model.acl.RightsChange;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.pending.PendingActions;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.service.PendingService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UserAdminService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The {@link PendingService}: one count of pending users (admins only) and the session's marks from
 * {@link RightsService}. A mark of a cluster removed meanwhile is left out.
 */
public final class PendingServiceImpl implements PendingService {

    private final UserAdminService users;
    private final ClusterRepository clusters;
    private final RightsService rights;

    /**
     * @param users the users (pending registrations)
     * @param clusters the cluster entries (names)
     * @param rights the session's marks
     */
    public PendingServiceImpl(
            UserAdminService users, ClusterRepository clusters, RightsService rights) {
        this.users = users;
        this.clusters = clusters;
        this.rights = rights;
    }

    @Override
    public PendingActions pending(long userId, String sessionId, boolean admin) {
        List<PendingActions.ChangedCluster> changed = new ArrayList<>();

        for (RightsChange c : rights.rightsChanged(userId, sessionId)) {
            Optional<Cluster> cluster = clusters.find(c.clusterId());

            if (cluster.isPresent()) {
                changed.add(new PendingActions.ChangedCluster(c, cluster.get().name()));
            }
        }

        PendingActions.Builder b = PendingActions.builder().rightsChanged(changed);

        if (admin) {
            b.registrations(users.pendingCount());
        }

        return b.build();
    }
}
