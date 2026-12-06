package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.cluster.Cluster;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The {@code cluster}, {@code cluster_node} and {@code cluster_address_map} tables. */
public interface ClusterRepository {

    /**
     * Stores a new cluster with its state, nodes and address map.
     *
     * @param cluster the cluster (its id is ignored)
     * @return the cluster with its id
     */
    Cluster insert(Cluster cluster);

    /**
     * Replaces a cluster's definition (name, nodes, CA, identity, map) and update time; its mode
     * and state stay.
     *
     * @param cluster the cluster
     * @return false when it is gone
     */
    boolean update(Cluster cluster);

    /**
     * Deletes a cluster; its nodes, map and users' certificates go with it.
     *
     * @param id the cluster
     * @return false when it was not there
     */
    boolean delete(long id);

    /**
     * @param id the cluster
     * @return it, if there
     */
    Optional<Cluster> find(long id);

    /**
     * @return every cluster, by name
     */
    List<Cluster> list();

    /**
     * @param userId a user
     * @return the pending clusters the user added, oldest first
     */
    List<Cluster> pendingCreatedBy(long userId);

    /**
     * Whether a name is taken, ignoring case.
     *
     * @param name the name
     * @param except a cluster to leave out (its own name), or null
     * @return true when another cluster has it
     */
    boolean nameTaken(String name, Long except);

    /**
     * Makes a pending cluster active (its creator enrolled, proven admin on {@code *}), in the
     * caller's transaction.
     *
     * @param id the cluster
     * @param at when
     * @return false when it is not there or not pending
     */
    boolean activate(long id, Instant at);
}
