package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.certificate.UserCertificate;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The {@code user_cert} table: one certificate at most per user and cluster. */
public interface UserCertRepository {

  /**
   * @param userId the user
   * @param clusterId the cluster
   * @return the user's certificate there, if any
   */
  Optional<UserCertificate> find(long userId, long clusterId);

  /**
   * @param userId the user
   * @return the user's certificates, by cluster id
   */
  List<UserCertificate> forUser(long userId);

  /**
   * Stores a certificate, replacing the user's one for that cluster.
   *
   * @param certificate the certificate
   * @return true when one was replaced
   */
  boolean save(UserCertificate certificate);

  /**
   * Deletes a user's certificate for a cluster.
   *
   * @param userId the user
   * @param clusterId the cluster
   * @return false when there was none
   */
  boolean delete(long userId, long clusterId);

  /**
   * Deletes every certificate whose stored proof says admin on {@code *}, but one user's (recovery
   * clearing the other UI admins): uploaded keys and D bindings alike.
   *
   * @param keepUserId the user whose certificates stay (the recovery account)
   * @return the rows deleted, by user then cluster
   */
  List<UserCertificate> deleteAdminAll(long keepUserId);

  /**
   * @param clusterId the cluster
   * @return how many users hold a certificate for it
   */
  int countForCluster(long clusterId);

  /**
   * Who holds a SPIFFE ID on a cluster (one UI user per SPIFFE ID per cluster, u5.md section 3.1
   * item 6). In a transaction it first takes a lock on (cluster, SPIFFE ID) held to its end, so two
   * transactions storing one identity cannot both see it free.
   *
   * @param clusterId the cluster
   * @param spiffeId the SPIFFE ID
   * @return the user holding it (the lowest id if several do, as stored before the rule)
   */
  Optional<Long> holder(long clusterId, String spiffeId);

  /**
   * Records a proof of admin on {@code *}.
   *
   * @param userId the user
   * @param clusterId the cluster
   * @param adminAll the answer
   * @param at when the rights were read
   */
  void recordProof(long userId, long clusterId, boolean adminAll, Instant at);

  /**
   * Whether a user holds a certificate, not expired, whose stored proof says admin on {@code *} and
   * was read at or after a time. The cluster exists: its certificates go with it.
   *
   * @param userId the user
   * @param since the oldest proof that counts
   * @param now now (certificates whose end of validity is not after it do not count)
   * @return true for at least one such certificate
   */
  boolean hasAdminProof(long userId, Instant since, Instant now);

  /**
   * The clusters where a user holds a certificate, not expired, whose stored proof says admin on
   * {@code *} and was read at or after a time.
   *
   * @param userId the user
   * @param since the oldest proof that counts
   * @param now now (certificates whose end of validity is not after it do not count)
   * @return the clusters' ids
   */
  Set<Long> adminProofClusters(long userId, Instant since, Instant now);

  /**
   * Whether a user has a stored private key on any cluster (then their last unlock method must
   * stay).
   *
   * @param userId the user
   * @return true when one is stored
   */
  boolean hasPrivateKey(long userId);
}
