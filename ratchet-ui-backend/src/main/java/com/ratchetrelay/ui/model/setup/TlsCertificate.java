package com.ratchetrelay.ui.model.setup;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A TLS certificate as the wizard shows it: never its key. {@code names} are its DNS and IP subject
 * alternative names.
 */
public final class TlsCertificate {

  private final String subject;
  private final List<String> names;
  private final String issuer;
  private final boolean selfSigned;
  private final Instant notBefore;
  private final Instant notAfter;
  private final List<TlsWarning> warnings;

  private TlsCertificate(Builder b) {
    this.subject = b.subject;
    this.names = List.copyOf(b.names);
    this.issuer = b.issuer;
    this.selfSigned = b.selfSigned;
    this.notBefore = b.notBefore;
    this.notAfter = b.notAfter;
    this.warnings = List.copyOf(b.warnings);
  }

  /**
   * @return a new builder
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * @param extra a warning more
   * @return this certificate with the warning added
   */
  public TlsCertificate withWarning(TlsWarning extra) {
    List<TlsWarning> all = new ArrayList<>(warnings);
    all.add(extra);
    return builder()
        .subject(subject)
        .names(names)
        .issuer(issuer)
        .selfSigned(selfSigned)
        .validity(notBefore, notAfter)
        .warnings(all)
        .build();
  }

  /**
   * @return the subject (RFC 2253)
   */
  public String subject() {
    return subject;
  }

  /**
   * @return the DNS and IP names
   */
  public List<String> names() {
    return names;
  }

  /**
   * @return the issuer (RFC 2253)
   */
  public String issuer() {
    return issuer;
  }

  /**
   * @return whether it is signed by its own key
   */
  public boolean selfSigned() {
    return selfSigned;
  }

  /**
   * @return valid from
   */
  public Instant notBefore() {
    return notBefore;
  }

  /**
   * @return valid until
   */
  public Instant notAfter() {
    return notAfter;
  }

  /**
   * @return what the step warns about
   */
  public List<TlsWarning> warnings() {
    return warnings;
  }

  /**
   * Whether a host is among its names: a DNS name (one {@code *.} wildcard label matches one label)
   * or an IP address.
   *
   * @param host the host, lower case; an IPv6 address in brackets or not
   * @return true when it matches
   */
  public boolean covers(String host) {
    boolean bracketed = host.startsWith("[") && host.endsWith("]");
    String bare = bracketed ? host.substring(1, host.length() - 1) : host;

    for (String name : names) {
      String n = name.toLowerCase(Locale.ROOT);

      if (n.equals(bare)) {
        return true;
      }

      if (n.startsWith("*.")) {
        int dot = bare.indexOf('.');

        if (dot > 0 && bare.substring(dot + 1).equals(n.substring(2))) {
          return true;
        }
      }
    }

    return false;
  }

  @Override
  public String toString() {
    return "TlsCertificate{subject=" + subject + ", notAfter=" + notAfter + "}";
  }

  /** Builds a {@link TlsCertificate}. */
  public static final class Builder {

    private String subject;
    private List<String> names = List.of();
    private String issuer;
    private boolean selfSigned;
    private Instant notBefore;
    private Instant notAfter;
    private List<TlsWarning> warnings = List.of();

    private Builder() {}

    /**
     * @param value the subject
     * @return this builder
     */
    public Builder subject(String value) {
      this.subject = value;
      return this;
    }

    /**
     * @param value the DNS and IP names
     * @return this builder
     */
    public Builder names(List<String> value) {
      this.names = value;
      return this;
    }

    /**
     * @param value the issuer
     * @return this builder
     */
    public Builder issuer(String value) {
      this.issuer = value;
      return this;
    }

    /**
     * @param value whether self-signed
     * @return this builder
     */
    public Builder selfSigned(boolean value) {
      this.selfSigned = value;
      return this;
    }

    /**
     * @param from valid from
     * @param until valid until
     * @return this builder
     */
    public Builder validity(Instant from, Instant until) {
      this.notBefore = from;
      this.notAfter = until;
      return this;
    }

    /**
     * @param value the warnings
     * @return this builder
     */
    public Builder warnings(List<TlsWarning> value) {
      this.warnings = value;
      return this;
    }

    /**
     * @return the certificate
     */
    public TlsCertificate build() {
      return new TlsCertificate(this);
    }
  }
}
