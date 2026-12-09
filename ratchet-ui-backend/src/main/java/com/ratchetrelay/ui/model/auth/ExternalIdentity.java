package com.ratchetrelay.ui.model.auth;

import com.ratchetrelay.ui.support.LocalAccountRules;
import java.util.Objects;
import java.util.Optional;

/**
 * Who an OIDC provider or GitHub says signed in. {@code provider} + {@code subject} is the
 * identity; the e-mail counts only when verified. The provider vouches for it through OIDC {@code
 * email_verified}, Entra's {@code xms_edov}, or GitHub's verified primary; the method's "verifies
 * e-mail" switch alone makes it verified for the allowed domains only: such an address never links
 * to another account, takes an address from one, or is stored as verified.
 */
public final class ExternalIdentity {

  private final String method;
  private final String provider;
  private final String subject;
  private final String email;
  private final boolean emailVerified;
  private final boolean emailVouched;
  private final String displayName;

  private ExternalIdentity(Builder b) {
    this.method = Objects.requireNonNull(b.method, "method");
    this.provider = Objects.requireNonNull(b.provider, "provider");
    this.subject = Objects.requireNonNull(b.subject, "subject");
    this.email = LocalAccountRules.normalizeEmail(b.email).orElse(null);
    this.emailVerified = this.email != null && (b.emailVouched || b.emailBySwitch);
    this.emailVouched = this.email != null && b.emailVouched;
    this.displayName = b.displayName;
  }

  /**
   * Starts an identity.
   *
   * @param method the login method's slug
   * @param provider the namespace: an OIDC issuer, or GitHub's API address
   * @param subject the provider's stable id of the user
   * @return a builder
   */
  public static Builder builder(String method, String provider, String subject) {
    return new Builder(method, provider, subject);
  }

  /**
   * @return the login method's slug
   */
  public String method() {
    return method;
  }

  /**
   * @return the namespace of the subject
   */
  public String provider() {
    return provider;
  }

  /**
   * @return the provider's id of the user
   */
  public String subject() {
    return subject;
  }

  /**
   * @return the e-mail, lower case; empty when none or not a usable address
   */
  public Optional<String> email() {
    return Optional.ofNullable(email);
  }

  /**
   * @return whether the e-mail is verified, by the provider or by the method's switch: enough for
   *     the allowed domains
   */
  public boolean emailVerified() {
    return emailVerified;
  }

  /**
   * @return whether the provider itself vouches for the e-mail (not only the method's switch):
   *     needed to link to another account by address, take an address from one, or store it as
   *     verified
   */
  public boolean emailVouched() {
    return emailVouched;
  }

  /**
   * @return the name the provider gives, if any
   */
  public Optional<String> displayName() {
    return Optional.ofNullable(displayName).map(String::strip).filter(s -> !s.isEmpty());
  }

  @Override
  public String toString() {
    return "ExternalIdentity{"
        + method
        + " "
        + subject
        + (emailVouched ? " verified" : emailVerified ? " verified by switch" : "")
        + "}";
  }

  /** Builds an {@link ExternalIdentity}. */
  public static final class Builder {

    private final String method;
    private final String provider;
    private final String subject;
    private String email;
    private boolean emailVouched;
    private boolean emailBySwitch;
    private String displayName;

    private Builder(String method, String provider, String subject) {
      this.method = method;
      this.provider = provider;
      this.subject = subject;
    }

    /**
     * @param value the e-mail, or null
     * @param verified whether the provider vouches for it
     * @return this builder
     */
    public Builder email(String value, boolean verified) {
      this.email = value;
      this.emailVouched = verified;
      this.emailBySwitch = false;
      return this;
    }

    /**
     * An e-mail the provider does not vouch for, counted verified by the method's "verifies e-mail"
     * switch: for the allowed domains only.
     *
     * @param value the e-mail, or null
     * @return this builder
     */
    public Builder emailVerifiedBySwitch(String value) {
      this.email = value;
      this.emailVouched = false;
      this.emailBySwitch = true;
      return this;
    }

    /**
     * @param value the name the provider gives, or null
     * @return this builder
     */
    public Builder displayName(String value) {
      this.displayName = value;
      return this;
    }

    /**
     * @return the identity
     */
    public ExternalIdentity build() {
      return new ExternalIdentity(this);
    }
  }
}
