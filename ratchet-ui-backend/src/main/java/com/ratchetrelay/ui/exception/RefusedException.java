package com.ratchetrelay.ui.exception;

import java.io.Serial;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A request the application refuses: bad input, nothing there, a clash, a value set by a preset, a
 * wrong state.
 */
public final class RefusedException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /** Why; each maps to an HTTP status. */
  public enum Reason {
    /** The input is not valid (400). */
    INVALID,
    /** Nothing by that name (404). */
    NOT_FOUND,
    /** Something by that name or of that kind exists (409). */
    EXISTS,
    /** A property or environment variable sets this; the UI does not change it (409). */
    PRESET,
    /**
     * The target is not in a state that allows this, such as approving a user who is not pending
     * (409).
     */
    STATE,
    /** An admin may not do this to their own account (409). */
    SELF,
    /** This would leave no enabled login method (409). */
    LAST_METHOD,
    /** This change would stop the caller signing in (409). */
    LOCKS_YOU_OUT,
    /**
     * Local accounts need mail (password resets, address confirmation): mail cannot be off while
     * they are on (409).
     */
    MAIL_REQUIRED,
    /** The user has no local account (409). */
    NO_LOCAL_ACCOUNT,
    /** Another user holds this e-mail address (409). */
    EMAIL_TAKEN,
    /** Mail is off, so this is not available (409). */
    NOT_AVAILABLE,
    /** No e-mail address of the user waits for its confirmation link (409). */
    NOTHING_TO_CONFIRM,
    /** A link's token is unknown, used or expired: one answer for all three (400). */
    TOKEN_INVALID,
    /** The mail check code is wrong (400). */
    CODE_WRONG,
    /** Too many failures in the last minute (429). */
    LIMITED,
    /** The user has no passkey or passphrase that unlocks (409). */
    NO_UNLOCK_METHOD,
    /** This is the user's last method that unlocks, and stored keys need it (409). */
    LAST_UNLOCK_METHOD,
    /** The PRF output or passphrase does not unlock: one answer for both (400). */
    UNLOCK_FAILED,
    /**
     * A passkey's answer does not check out: challenge, origin, signature, flags, or another user's
     * (400).
     */
    WEBAUTHN_FAILED,
    /** An uploaded certificate or key cannot be used (400). */
    CERTIFICATE_INVALID,
    /** The private key does not belong to the certificate (400). */
    KEY_MISMATCH,
    /** The certificate holds no SPIFFE ID the server takes as a principal (400). */
    NO_SPIFFE_ID,
    /** The certificate has expired (400). */
    EXPIRED,
    /** The certificate is not valid yet (400). */
    NOT_YET_VALID,
    /** The user has no certificate for the cluster (409). */
    NO_CERTIFICATE,
    /** The user's certificate is not proven admin on {@code *} on the cluster (403). */
    NOT_ADMIN,
    /**
     * The TLS handshake with the cluster failed: it refused the certificate, or its own did not
     * check (422).
     */
    TLS_REFUSED,
    /** No node of the cluster could be reached (502). */
    CONNECTION_FAILED,
    /** The cluster did not answer in time (504). */
    TIMEOUT,
    /** The cluster refused: the certificate has no right to this (403). */
    DENIED,
    /** The thing changed since the version the caller read (409). */
    STALE_VERSION,
    /** The cluster's state does not allow this: it exists, it is done, a floor (409). */
    CONFLICT,
    /** The cluster is busy or between leaders: try again shortly (503). */
    RETRY,
    /** The cluster failed inside (502). */
    SERVER_ERROR,
    /** An extension on the cluster refused the message (422). */
    REJECTED,
    /** The node still holds the cluster's member list and cannot leave yet (409). */
    NODE_HOLDS_MEMBER_LIST,
    /** The topic was created but gone again before it could be read (409). */
    GONE_AFTER_CREATE,
    /** The change removes data and was not confirmed (409). */
    CONFIRM_REDUCTION,
    /** The stored certificate has expired: replace it (409). */
    CERTIFICATE_EXPIRED,
    /** A signed issuer chain does not check: what is wrong is in the message (400). */
    ISSUER_INVALID,
    /** A signed issuer chain was made for another key than the one waiting (400). */
    ISSUER_KEY_MISMATCH,
    /**
     * The cluster is pending: only its creator acts on it, and no one uses it until it is active
     * (409).
     */
    CLUSTER_PENDING,
    /** The cluster has no signed issuer yet: a key waits for the operator's chain (409). */
    NO_ISSUER,
    /** The cluster's intermediate CA has ended: no session certificate until a rekey (409). */
    ISSUER_EXPIRED,
    /** The issuer key store asked for is not configured on this UI (400). */
    KEY_STORE_UNAVAILABLE,
    /** Another UI user holds this SPIFFE ID on the cluster (409). */
    IDENTITY_IN_USE,
    /**
     * An enrollment's challenge is unknown, used, expired, or another session's, user's or
     * cluster's: one answer for all (400).
     */
    CHALLENGE_INVALID,
    /** An enrollment's signature over its challenge does not check with the leaf's key (400). */
    SIGNATURE_INVALID,
    /**
     * An enrolled certificate does not chain to the cluster's client CA, or chains through this
     * UI's own issuer, or is not for clients (400).
     */
    UNTRUSTED_CERTIFICATE,
    /**
     * An enrolled certificate's SPIFFE ID is outside the cluster's trust domain or its issuer's
     * name constraint (400).
     */
    OUTSIDE_TRUST_DOMAIN,
    /** A recovery route while recovery is not running (409). */
    NOT_RECOVERING,
    /**
     * The route needs a signed-in user and the session has none, such as a setup or recovery
     * token's session alone (401).
     */
    NOT_SIGNED_IN,
    /**
     * The session lacks what the route needs, such as a UI admin's rights or a setup session: one
     * answer for every route rule (403).
     */
    NOT_ALLOWED,
    /**
     * The request's CSRF token is missing or does not match the session's: reload the page (403).
     */
    CSRF_TOKEN;

    /**
     * @return the form in problem details, lower camel case
     */
    public String id() {
      return Problems.reason(this);
    }
  }

  private final Reason reason;
  private final transient Map<String, Object> properties;

  /**
   * @param reason why
   * @param message what to tell the caller; never a secret
   */
  public RefusedException(Reason reason, String message) {
    this(reason, message, Map.of());
  }

  /**
   * @param reason why
   * @param message what to tell the caller; never a secret
   * @param properties more members of the problem, in order (null values are written as null);
   *     never a secret or a message value
   */
  public RefusedException(Reason reason, String message, Map<String, Object> properties) {
    super(message);
    this.reason = reason;
    this.properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
  }

  /**
   * The same refusal with one more property.
   *
   * @param name the property
   * @param value its value
   * @return a new exception
   */
  public RefusedException with(String name, Object value) {
    Map<String, Object> more = new LinkedHashMap<>(properties);
    more.put(name, value);
    RefusedException e = new RefusedException(reason, getMessage(), more);
    e.setStackTrace(getStackTrace());
    return e;
  }

  /**
   * @return more members of the problem, in order
   */
  public Map<String, Object> properties() {
    return properties;
  }

  /**
   * @return why
   */
  public Reason reason() {
    return reason;
  }
}
