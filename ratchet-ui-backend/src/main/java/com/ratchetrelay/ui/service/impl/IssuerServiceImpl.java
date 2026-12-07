package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.crypto.CertificateMinter;
import com.ratchetrelay.ui.crypto.DatabaseIssuerKey;
import com.ratchetrelay.ui.crypto.IssuerKey;
import com.ratchetrelay.ui.crypto.IssuerKeySeal;
import com.ratchetrelay.ui.crypto.IssuerSigner;
import com.ratchetrelay.ui.crypto.Pkcs11Token;
import com.ratchetrelay.ui.event.IssuerChangedEvent;
import com.ratchetrelay.ui.exception.IssuerUnavailableException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.issuer.CheckedIssuerChain;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.model.issuer.IssuerStatus;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.support.IssuerChains;
import com.ratchetrelay.ui.support.Pem;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;

/**
 * The {@link IssuerService}. Keys are kept in the database, sealed with the master key ({@link
 * IssuerKeySeal}), or on the PKCS#11 token when one is configured ({@link Pkcs11Token}; the label
 * in {@code key_ref}). Audited: {@code issuer.key-made}, {@code issuer.upload} (ok, failed,
 * denied), {@code issuer.discard}; never a key, a sealed value, a PIN or a CSR. A token key the UI
 * stops using (discarded, replaced) is left on the token: its row names it ({@code
 * key-left-on-token}, {@code replaced-key-left-on-token}).
 */
public final class IssuerServiceImpl implements IssuerService {

  private static final Logger LOG = LoggerFactory.getLogger(IssuerServiceImpl.class);

  private static final String KEY_MADE = "issuer.key-made";
  private static final String UPLOAD = "issuer.upload";
  private static final String DISCARD = "issuer.discard";
  private static final String REKEY = "issuer.rekey";

  private final Database database;
  private final ClusterRepository clusters;
  private final IssuerRepository issuers;
  private final UserCertRepository certificates;
  private final IssuerKeySeal seal;
  private final CertificateMinter minter;
  private final RightsService rights;
  private final AccessSettingService settings;
  private final AuditService audit;
  private final Clock clock;
  private final SecureRandom random;
  private final ApplicationEventPublisher events;
  private final Pkcs11Token token;

  /**
   * @param database the database (transactions)
   * @param clusters the cluster entries
   * @param issuers the issuers
   * @param certificates the users' certificates (who may read an active cluster's issuer)
   * @param seal seals the keys
   * @param minter makes the CSRs
   * @param rights the users' rights (the proof of admin on {@code *})
   * @param settings the banner window
   * @param audit the audit log
   * @param clock the clock
   * @param random the source of the keys
   * @param events publishes {@link IssuerChangedEvent}
   * @param token the PKCS#11 token, when one is configured
   */
  public IssuerServiceImpl(
      Database database,
      ClusterRepository clusters,
      IssuerRepository issuers,
      UserCertRepository certificates,
      IssuerKeySeal seal,
      CertificateMinter minter,
      RightsService rights,
      AccessSettingService settings,
      AuditService audit,
      Clock clock,
      SecureRandom random,
      ApplicationEventPublisher events,
      Optional<Pkcs11Token> token) {
    this.database = database;
    this.clusters = clusters;
    this.issuers = issuers;
    this.certificates = certificates;
    this.seal = seal;
    this.minter = minter;
    this.rights = rights;
    this.settings = settings;
    this.audit = audit;
    this.clock = clock;
    this.random = random;
    this.events = events;
    this.token = token.orElse(null);
  }

  @Override
  public List<IssuerKeyStore> keyStores() {
    return token == null
        ? List.of(IssuerKeyStore.DATABASE)
        : List.of(IssuerKeyStore.DATABASE, IssuerKeyStore.PKCS11);
  }

  @Override
  public Issuer makeKey(long userId, Cluster cluster, boolean rekey, IssuerKeyStore keyStore) {
    return switch (keyStore) {
      case DATABASE -> makeDatabaseKey(userId, cluster, rekey);
      case PKCS11 -> makeTokenKey(userId, cluster, rekey);
    };
  }

  @Override
  public IssuerStatus status(long userId, boolean admin, long clusterId) {
    Cluster cluster = cluster(userId, admin, clusterId);

    if (cluster.isPending()) {
      requireCreator(userId, admin, cluster);
    } else if (certificates.find(userId, clusterId).isEmpty()) {
      throw new RefusedException(
          RefusedException.Reason.NO_CERTIFICATE,
          "you have no certificate for cluster " + clusterId + ": enroll first");
    }

    return status(cluster);
  }

  @Override
  public IssuerStatus upload(
      long userId, String sessionId, boolean admin, long clusterId, String chain) {
    Cluster cluster = cluster(userId, admin, clusterId);
    String principal = requireActor(userId, sessionId, admin, cluster, UPLOAD);
    Issuer waiting =
        issuers
            .find(clusterId, IssuerState.WAITING)
            .orElseThrow(() ->
                new RefusedException(
                    RefusedException.Reason.STATE,
                    "no key waits for a signed chain on cluster " + clusterId + ": rekey first"));
    Instant now = clock.instant();
    CheckedIssuerChain checked;

    try {
      checked =
          IssuerChains.check(
              chain, waiting.publicKeySha256(), now, settings.current().issuerBanner());
    } catch (RefusedException e) {
      audit.record(
          event(UPLOAD, AuditOutcome.FAILED, userId, cluster, principal)
              .detail("issuer-id", Long.toString(waiting.id()))
              .detail("reason", e.reason().id())
              .build());
      throw e;
    }

    Optional<Issuer> replaced = issuers.find(clusterId, IssuerState.ACTIVE);
    database.inTransaction(() -> {
      activate(userId, cluster, principal, waiting, checked, now);
      return null;
    });
    events.publishEvent(new IssuerChangedEvent(clusterId));
    replaced.ifPresent(IssuerServiceImpl::leftOnToken);
    return status(cluster);
  }

  @Override
  public IssuerStatus rekey(
      long userId, String sessionId, boolean admin, long clusterId, IssuerKeyStore keyStore) {
    Cluster cluster = cluster(userId, admin, clusterId);
    requireActor(userId, sessionId, admin, cluster, REKEY);
    Optional<Issuer> active = issuers.find(clusterId, IssuerState.ACTIVE);
    IssuerKeyStore store =
        keyStore != null ? keyStore : active.map(Issuer::keyStore).orElse(IssuerKeyStore.DATABASE);
    requireKeyStore(store);

    if (issuers.find(clusterId, IssuerState.WAITING).isPresent()) {
      throw new RefusedException(
          RefusedException.Reason.EXISTS,
          "a key already waits for a signed chain on cluster "
              + clusterId
              + ": upload its chain or discard it first");
    }

    makeKey(userId, cluster, active.isPresent(), store);
    return status(cluster);
  }

  @Override
  public void discard(long userId, String sessionId, boolean admin, long clusterId) {
    Cluster cluster = cluster(userId, admin, clusterId);
    String principal = requireActor(userId, sessionId, admin, cluster, DISCARD);
    Issuer waiting =
        issuers
            .find(clusterId, IssuerState.WAITING)
            .orElseThrow(() ->
                new RefusedException(
                    RefusedException.Reason.NOT_FOUND,
                    "no key waits for a signed chain on cluster " + clusterId));
    database.inTransaction(() -> {
      issuers.delete(waiting.id());
      audit.record(
          event(DISCARD, AuditOutcome.OK, userId, cluster, principal)
              .detail("issuer-id", Long.toString(waiting.id()))
              .detail("key-store", waiting.keyStore().id())
              .detail("key-left-on-token", tokenLabel(waiting))
              .build());
      return null;
    });
    leftOnToken(waiting);
  }

  @Override
  public Optional<Issuer> active(long clusterId) {
    return issuers.find(clusterId, IssuerState.ACTIVE);
  }

  @Override
  public List<String> tokenKeyLabels(long clusterId) {
    List<String> labels = new ArrayList<>();

    for (IssuerState state : List.of(IssuerState.ACTIVE, IssuerState.WAITING)) {
      issuers.find(clusterId, state).map(IssuerServiceImpl::tokenLabel).ifPresent(labels::add);
    }

    return labels;
  }

  @Override
  public IssuerSigner signer(long clusterId) {
    Issuer active =
        issuers.find(clusterId, IssuerState.ACTIVE).orElseThrow(() -> noSignedIssuer(clusterId));
    Instant end = active.notAfter().orElseThrow();

    if (!end.isAfter(clock.instant())) {
      throw issuerExpired(clusterId, end);
    }

    X509Certificate intermediate =
        Pem.certificates(active.certificate().orElseThrow(), "stored intermediate").get(0);
    return new IssuerSigner(
        active.id(),
        clusterId,
        openKey(active, intermediate.getPublicKey()),
        intermediate,
        active.fingerprint().orElseThrow());
  }

  /** The active issuer's key, opened for one issuance from where it is kept. */
  private IssuerKey openKey(Issuer active, PublicKey expected) {
    return switch (active.keyStore()) {
      case DATABASE -> {
        String sealed =
            issuers
                .sealedKey(active.id())
                .orElseThrow(() ->
                    new IllegalStateException("issuer " + active.id() + " has no stored key"));
        yield seal.open(active.clusterId(), active.id(), sealed, expected);
      }
      case PKCS11 -> {
        if (token == null) {
          throw new IssuerUnavailableException(
              "the issuer key of cluster "
                  + active.clusterId()
                  + " is on a PKCS#11 token, and none is configured: set"
                  + " RATCHET_UI_ISSUER_PKCS11_LIBRARY and the others");
        }

        yield token.open(active.keyRef().orElseThrow(), expected);
      }
    };
  }

  private Issuer makeDatabaseKey(long userId, Cluster cluster, boolean rekey) {
    DatabaseIssuerKey key = DatabaseIssuerKey.generate(random);
    Issuer draft = draft(userId, cluster, IssuerKeyStore.DATABASE, key, null);
    return database.inTransaction(() -> insert(userId, cluster, rekey, draft, key));
  }

  /**
   * Makes the key on the token first, then stores its row. A row that is not stored leaves the key
   * on the token: logged, for the operator.
   */
  private Issuer makeTokenKey(long userId, Cluster cluster, boolean rekey) {
    requireKeyStore(IssuerKeyStore.PKCS11);
    byte[] suffix = new byte[6];
    random.nextBytes(suffix);
    String label = "ratchet-ui-" + cluster.id() + "-" + HexFormat.of().formatHex(suffix);
    IssuerKey key = token.make(label);
    Issuer draft = draft(userId, cluster, IssuerKeyStore.PKCS11, key, label);

    try {
      return database.inTransaction(() -> insert(userId, cluster, rekey, draft, null));
    } catch (RuntimeException | Error e) {
      LOG.warn(
          "The issuer key {} was made on the PKCS#11 token but not stored: delete it from the"
              + " token",
          label);
      throw e;
    }
  }

  private Issuer draft(
      long userId, Cluster cluster, IssuerKeyStore store, IssuerKey key, String label) {
    return Issuer.builder()
        .clusterId(cluster.id())
        .state(IssuerState.WAITING)
        .keyStore(store)
        .keyRef(label)
        .publicKeySha256(key.publicKeySha256())
        .csr(minter.csr(key, cluster.name()))
        .createdBy(userId)
        .createdAt(clock.instant())
        .build();
  }

  /**
   * @throws RefusedException KEY_STORE_UNAVAILABLE
   */
  private void requireKeyStore(IssuerKeyStore store) {
    if (!keyStores().contains(store)) {
      throw new RefusedException(
          RefusedException.Reason.KEY_STORE_UNAVAILABLE,
          "keyStore "
              + store.id()
              + ": no PKCS#11 token is configured on this UI (RATCHET_UI_ISSUER_PKCS11_LIBRARY)");
    }
  }

  /** The label of an issuer's key on the token, or null when it is kept in the database. */
  private static String tokenLabel(Issuer issuer) {
    return issuer.keyStore() == IssuerKeyStore.PKCS11 ? issuer.keyRef().orElse(null) : null;
  }

  /** Says in the log that a token key is no longer used, for the operator to delete. */
  private static void leftOnToken(Issuer dropped) {
    String label = tokenLabel(dropped);

    if (label != null) {
      LOG.info(
          "The issuer key {} on the PKCS#11 token is no longer used: delete it from the token",
          label);
    }
  }

  /**
   * @param clusterId the cluster
   * @return 409 {@code no-issuer}: the cluster's key waits for the operator's chain
   */
  public static RefusedException noSignedIssuer(long clusterId) {
    String message =
        "cluster " + clusterId + " has no signed issuer: its key waits for the operator's chain";
    return new RefusedException(RefusedException.Reason.NO_ISSUER, message);
  }

  /**
   * The refusal of a call on a cluster whose intermediate has ended.
   *
   * @param clusterId the cluster
   * @param end when its intermediate ended
   * @return 409 {@code issuer-expired}
   */
  public static RefusedException issuerExpired(long clusterId, Instant end) {
    return new RefusedException(
        RefusedException.Reason.ISSUER_EXPIRED,
        "the issuer of cluster "
            + clusterId
            + " ended at "
            + end
            + ": its admins must rekey and upload a new signed chain",
        Map.of("notAfter", end.toString()));
  }

  /** The cluster, in mode issued, as this reader may see it. */
  private Cluster cluster(long userId, boolean admin, long clusterId) {
    Cluster cluster =
        clusters
            .find(clusterId)
            .filter(c -> !c.isPending() || admin || isCreator(userId, c))
            .orElseThrow(() ->
                new RefusedException(RefusedException.Reason.NOT_FOUND, "no cluster " + clusterId));

    if (cluster.mode() != ClusterMode.ISSUED) {
      throw new RefusedException(
          RefusedException.Reason.STATE,
          "cluster " + clusterId + " is in mode " + cluster.mode().id() + ": it has no issuer");
    }

    return cluster;
  }

  /**
   * Who may change an issuer: the creator of a pending cluster; on an active one, a user proven
   * admin on {@code *} there.
   *
   * @return the principal used, null on a pending cluster
   */
  private String requireActor(
      long userId, String sessionId, boolean admin, Cluster cluster, String action) {
    if (cluster.isPending()) {
      requireCreator(userId, admin, cluster);
      return null;
    }

    Rights proof = rights.me(userId, sessionId, cluster.id(), false);

    if (!proof.admin()) {
      audit.record(
          event(
                  action.equals(REKEY) ? KEY_MADE : action,
                  AuditOutcome.DENIED,
                  userId,
                  cluster,
                  proof.principal())
              .detail("reason", RefusedException.Reason.NOT_ADMIN.id())
              .build());
      throw new RefusedException(
          RefusedException.Reason.NOT_ADMIN,
          proof.principal()
              + " is not admin on * on this cluster: only its admins change its"
              + " issuer");
    }

    return proof.principal();
  }

  /** On a pending cluster, only its creator acts; any UI admin once the creator is gone. */
  private static void requireCreator(long userId, boolean admin, Cluster cluster) {
    boolean orphan = cluster.createdBy().isEmpty();

    if (!isCreator(userId, cluster) && !(orphan && admin)) {
      throw new RefusedException(
          RefusedException.Reason.CLUSTER_PENDING,
          "cluster "
              + cluster.id()
              + " is pending: only the user who added it acts on it until it is"
              + " active");
    }
  }

  private static boolean isCreator(long userId, Cluster cluster) {
    return cluster.createdBy().map(c -> c == userId).orElse(false);
  }

  private IssuerStatus status(Cluster cluster) {
    Instant now = clock.instant();
    Optional<Issuer> active = issuers.find(cluster.id(), IssuerState.ACTIVE);
    List<String> warnings = new ArrayList<>();

    if (active.isPresent()) {
      Issuer a = active.get();
      Instant end = a.notAfter().orElseThrow();

      if (!end.isAfter(now)) {
        warnings.add(
            "this issuer ended at "
                + end
                + ": no one can connect until a rekey's chain is uploaded");
      } else if (end.isBefore(now.plus(bannerWindow()))) {
        warnings.add(IssuerChains.endsSoon(end, now));
      }

      if (a.nameConstraint().isEmpty()) {
        warnings.add(IssuerChains.NO_CONSTRAINT);
      }
    }

    return new IssuerStatus(
        cluster,
        active.orElse(null),
        issuers.find(cluster.id(), IssuerState.WAITING).orElse(null),
        warnings);
  }

  private Duration bannerWindow() {
    return settings.current().issuerBanner();
  }

  private static AuditEvent.Builder event(
      String action, AuditOutcome outcome, long userId, Cluster cluster, String principal) {
    return AuditEvent.builder(action, outcome)
        .userId(userId)
        .target(Long.toString(cluster.id()))
        .clusterId(cluster.id())
        .principal(principal);
  }

  /** Stores the row, and the sealed key when it is kept in the database. */
  private Issuer insert(
      long userId, Cluster cluster, boolean rekey, Issuer draft, DatabaseIssuerKey sealable) {
    Issuer saved = issuers.insert(draft);

    if (sealable != null) {
      issuers.storeKey(saved.id(), seal.seal(cluster.id(), saved.id(), sealable));
    }

    audit.record(
        AuditEvent.builder(KEY_MADE, AuditOutcome.OK)
            .userId(userId)
            .target(Long.toString(cluster.id()))
            .clusterId(cluster.id())
            .detail("issuer-id", Long.toString(saved.id()))
            .detail("key-store", saved.keyStore().id())
            .detail("key-ref", tokenLabel(saved))
            .detail("public-key-sha256", saved.publicKeySha256())
            .detail("rekey", Boolean.toString(rekey))
            .build());
    return saved;
  }

  private void activate(
      long userId,
      Cluster cluster,
      String principal,
      Issuer waiting,
      CheckedIssuerChain checked,
      Instant now) {
    Optional<Issuer> old = issuers.find(cluster.id(), IssuerState.ACTIVE);
    old.ifPresent(o -> issuers.delete(o.id()));

    if (!issuers.activate(waiting.id(), checked, now)) {
      throw new RefusedException(
          RefusedException.Reason.STATE,
          "the waiting key changed meanwhile: read the issuer again");
    }

    String warnings = checked.warnings().isEmpty() ? null : String.join("; ", checked.warnings());
    audit.record(
        event(UPLOAD, AuditOutcome.OK, userId, cluster, principal)
            .detail("issuer-id", Long.toString(waiting.id()))
            .detail("subject", checked.intermediate().getSubjectX500Principal().getName())
            .detail("fingerprint", checked.fingerprint())
            .detail("not-after", checked.notAfter().toString())
            .detail("name-constraint", checked.nameConstraint().orElse(null))
            .detail("anchor-fingerprint", checked.anchorFingerprint())
            .detail("replaced", old.flatMap(Issuer::fingerprint).orElse(null))
            .detail(
                "replaced-key-left-on-token", old.map(IssuerServiceImpl::tokenLabel).orElse(null))
            .detail("warning", warnings)
            .build());
  }
}
