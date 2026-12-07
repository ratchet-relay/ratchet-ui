package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterCreated;
import com.ratchetrelay.ui.model.cluster.ClusterDefinition;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import java.util.List;
import java.util.function.Consumer;

/**
 * Cluster entries (u3.md section 2, u5.md section 4.1). Every active user lists the active ones. A
 * UI admin adds one: in mode {@code uploaded} with their own certificate for it, which must prove
 * admin on {@code *} there; in mode {@code issued} as a pending cluster with a waiting issuer key
 * and CSR, active once its creator enrolls (a later version). A user proven admin on {@code *} on
 * an active cluster changes or removes it; a pending one only its creator (any UI admin once the
 * creator is gone), with no connection. Pending clusters are seen by UI admins and their creator
 * only.
 */
public interface ClusterService {

  /**
   * @param userId the reader
   * @param admin whether the reader is a UI admin
   * @return every cluster the reader sees, by name
   */
  List<Cluster> list(long userId, boolean admin);

  /**
   * @param userId the reader
   * @param admin whether the reader is a UI admin
   * @param id the cluster
   * @return it
   * @throws RefusedException NOT_FOUND, also for a pending cluster the reader does not see
   */
  Cluster get(long userId, boolean admin, long id);

  /**
   * Adds a cluster: checks the definition and the certificate, connects with it, proves admin on
   * {@code *}, then saves both; the client goes to the session's pool.
   *
   * @param userId the adder
   * @param sessionId the adder's session, unlocked
   * @param mode the mode
   * @param definition the definition
   * @param upload the adder's certificate and key; wiped here
   * @return the cluster and the adder's certificate
   * @throws RefusedException INVALID (also for mode {@code issued}), EXISTS, NOT_ADMIN,
   *     NO_UNLOCK_METHOD, the certificate checks' reasons and the connection failures
   * @throws LockedException when the session is locked
   */
  default ClusterCreated create(
      long userId,
      String sessionId,
      ClusterMode mode,
      ClusterDefinition definition,
      CertificateUpload upload) {
    return create(userId, sessionId, mode, definition, upload, saved -> {});
  }

  /**
   * Adds a cluster as {@link #create(long, String, ClusterMode, ClusterDefinition,
   * CertificateUpload)}, and runs more work in the transaction that saves it (the wizard's cluster
   * step finishes setup there). When that work throws, nothing is saved.
   *
   * @param userId the adder
   * @param sessionId the adder's session, unlocked
   * @param mode the mode
   * @param definition the definition
   * @param upload the adder's certificate and key; wiped here
   * @param alsoInTransaction given the saved cluster, inside the transaction
   * @return the cluster and the adder's certificate
   * @throws RefusedException as the other form
   * @throws LockedException when the session is locked
   */
  ClusterCreated create(
      long userId,
      String sessionId,
      ClusterMode mode,
      ClusterDefinition definition,
      CertificateUpload upload,
      Consumer<Cluster> alsoInTransaction);

  /**
   * Adds a cluster in mode {@code issued}: checks the definition, then saves it pending with a
   * waiting issuer key and CSR in one transaction. No connection: the operator signs the CSR first.
   * Audited ({@code cluster.create}, {@code issuer.key-made}).
   *
   * @param userId the adder, a UI admin
   * @param sessionId the adder's session, unlocked
   * @param definition the definition, with a trust domain or a server identity (the CSR's command
   *     constrains the intermediate to its trust domain)
   * @param keyStore where the issuer key is kept
   * @return the cluster, pending
   * @throws RefusedException INVALID (also when neither is given), EXISTS, NO_UNLOCK_METHOD,
   *     KEY_STORE_UNAVAILABLE
   * @throws LockedException when the session is locked
   * @throws com.ratchetrelay.ui.exception.IssuerUnavailableException the token failed: nothing is
   *     saved
   */
  Cluster createIssued(
      long userId, String sessionId, ClusterDefinition definition, IssuerKeyStore keyStore);

  /**
   * Changes a cluster. An active one: after connecting to the new definition with the caller's key;
   * its clients close. A pending one: by its creator, with no connection.
   *
   * @param userId the caller, proven admin on {@code *} there (or the pending cluster's creator)
   * @param sessionId the caller's session, unlocked
   * @param admin whether the caller is a UI admin
   * @param id the cluster
   * @param definition the new definition (the identity left out keeps the stored one)
   * @return the cluster as saved
   * @throws RefusedException NOT_FOUND, INVALID, EXISTS, NOT_ADMIN, NO_CERTIFICATE,
   *     CLUSTER_PENDING, and the connection failures
   * @throws LockedException when the session is locked
   */
  Cluster update(
      long userId, String sessionId, boolean admin, long id, ClusterDefinition definition);

  /**
   * Removes a cluster with every user's certificate for it, and its issuers. Its clients close.
   *
   * @param userId the caller, proven admin on {@code *} there (or the pending cluster's creator)
   * @param sessionId the caller's session (unlocked unless a proof less than the cache time old is
   *     cached)
   * @param admin whether the caller is a UI admin
   * @param id the cluster
   * @throws RefusedException NOT_FOUND, NOT_ADMIN, NO_CERTIFICATE, CLUSTER_PENDING
   * @throws LockedException when a proof must be read and the session is locked
   */
  void delete(long userId, String sessionId, boolean admin, long id);
}
