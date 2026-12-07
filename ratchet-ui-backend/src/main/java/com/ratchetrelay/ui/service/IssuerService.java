package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.crypto.IssuerSigner;
import com.ratchetrelay.ui.exception.IssuerUnavailableException;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import com.ratchetrelay.ui.model.issuer.IssuerStatus;
import java.util.List;
import java.util.Optional;

/**
 * The issuers of clusters in mode {@code issued}: the UI's intermediate CA per cluster (u5.md
 * section 2). The UI makes an EC P-256 key and a CSR; the operator signs it; the signed chain is
 * checked and taken. A rekey makes a second, waiting key next to the active one; its chain replaces
 * the active one. A key is kept in the database (sealed with the master key) or, when one is
 * configured, on a PKCS#11 token; a rekey may move it from one to the other. A key on a token that
 * the UI stops using is left there for the operator, named in the audit log.
 *
 * <p>Who (section 2.4): on a pending cluster, its creator (any UI admin once the creator is gone);
 * on an active one, users with a certificate there read it, and users proven admin on {@code *}
 * there (as {@code PUT /api/clusters/{id}}) upload, rekey and discard. A pending cluster is not
 * found for anyone else who is not a UI admin.
 */
public interface IssuerService {

  /**
   * @return the stores a new issuer key may be kept in: {@code database} always, {@code pkcs11}
   *     when a token is configured
   */
  List<IssuerKeyStore> keyStores();

  /**
   * Makes a waiting key and CSR for a cluster, in the caller's transaction, audited ({@code
   * issuer.key-made}). No check of who: the caller made them.
   *
   * @param userId who
   * @param cluster the cluster, stored, mode {@code issued}
   * @param rekey whether it is a rekey (an active issuer may exist)
   * @param keyStore where the key is kept
   * @return the waiting issuer
   * @throws RefusedException KEY_STORE_UNAVAILABLE (not configured)
   * @throws IssuerUnavailableException the token failed
   */
  Issuer makeKey(long userId, Cluster cluster, boolean rekey, IssuerKeyStore keyStore);

  /**
   * @param userId the reader
   * @param admin whether the reader is a UI admin
   * @param clusterId the cluster
   * @return its issuers
   * @throws RefusedException NOT_FOUND, STATE (not mode {@code issued}), CLUSTER_PENDING,
   *     NO_CERTIFICATE (active, and the reader has no certificate there)
   */
  IssuerStatus status(long userId, boolean admin, long clusterId);

  /**
   * Takes the operator's signed chain for the waiting key: checked, then it becomes the active
   * issuer, replacing the one before (a rekey). Audited ({@code issuer.upload}); publishes {@code
   * IssuerChangedEvent}.
   *
   * @param userId the caller
   * @param sessionId the caller's session
   * @param admin whether the caller is a UI admin
   * @param clusterId the cluster
   * @param chain the PEM text: the intermediate, then the client CA (and any CA above it)
   * @return its issuers now
   * @throws RefusedException NOT_FOUND, STATE (no key waits), CLUSTER_PENDING, NOT_ADMIN,
   *     ISSUER_INVALID, ISSUER_KEY_MISMATCH
   * @throws LockedException when a proof must be read and the session is locked
   */
  IssuerStatus upload(long userId, String sessionId, boolean admin, long clusterId, String chain);

  /**
   * Makes a new waiting key and CSR next to the active issuer.
   *
   * @param userId the caller
   * @param sessionId the caller's session
   * @param admin whether the caller is a UI admin
   * @param clusterId the cluster
   * @param keyStore where the new key is kept; null: where the active one is
   * @return its issuers now
   * @throws RefusedException NOT_FOUND, EXISTS (a key waits already), CLUSTER_PENDING, NOT_ADMIN,
   *     KEY_STORE_UNAVAILABLE
   * @throws LockedException when a proof must be read and the session is locked
   * @throws IssuerUnavailableException the token failed
   */
  IssuerStatus rekey(
      long userId, String sessionId, boolean admin, long clusterId, IssuerKeyStore keyStore);

  /**
   * Drops the waiting key and CSR. Audited ({@code issuer.discard}).
   *
   * @param userId the caller
   * @param sessionId the caller's session
   * @param admin whether the caller is a UI admin
   * @param clusterId the cluster
   * @throws RefusedException NOT_FOUND (also when no key waits), CLUSTER_PENDING, NOT_ADMIN
   * @throws LockedException when a proof must be read and the session is locked
   */
  void discard(long userId, String sessionId, boolean admin, long clusterId);

  /**
   * The active issuer of a cluster, for the cluster views ({@code ready}, {@code notAfter}); no
   * check of who.
   *
   * @param clusterId the cluster
   * @return its active issuer, if any
   */
  Optional<Issuer> active(long clusterId);

  /**
   * The labels of a cluster's issuer keys on the PKCS#11 token, for the audit row of its removal:
   * the keys stay on the token for the operator. No check of who.
   *
   * @param clusterId the cluster
   * @return the labels, active first; empty when none is on a token
   */
  List<String> tokenKeyLabels(long clusterId);

  /**
   * The active issuer of a cluster, ready to sign a session certificate: its key opened from the
   * database or the token for this issuance (never cached). No check of who: the call path checked
   * the caller.
   *
   * @param clusterId the cluster
   * @return the signer
   * @throws RefusedException NO_ISSUER (no active issuer), ISSUER_EXPIRED (it has ended)
   * @throws IssuerUnavailableException its key is on a token that cannot be used now
   */
  IssuerSigner signer(long clusterId);
}
