package com.ratchetrelay.ui.model.banner;

import java.time.Instant;
import java.util.Objects;

/**
 * Tells a user who is no longer a UI admin why ({@link BannerKind#ADMIN_LOST}): the rights read
 * that found the rule gone ({@link AdminLostCause#DROPPED}), or the newest proof of admin on {@code
 * *}, older than {@code admin.proof-hours} ({@link AdminLostCause#STALE}).
 */
public final class AdminLostBanner {

  private final AdminLostCause cause;
  private final long clusterId;
  private final String clusterName;
  private final String principal;
  private final Instant checkedAt;
  private final boolean rightsKnown;
  private final boolean bootstrapOnly;
  private final long proofHours;

  private AdminLostBanner(Builder b) {
    this.cause = Objects.requireNonNull(b.cause, "cause");
    this.clusterId = b.clusterId;
    this.clusterName = Objects.requireNonNull(b.clusterName, "clusterName");
    this.principal = Objects.requireNonNull(b.principal, "principal");
    this.checkedAt = Objects.requireNonNull(b.checkedAt, "checkedAt");
    this.rightsKnown = b.rightsKnown;
    this.bootstrapOnly = b.bootstrapOnly;
    this.proofHours = b.proofHours;
  }

  /**
   * @param cause why the user is no longer a UI admin
   * @return a builder
   */
  public static Builder builder(AdminLostCause cause) {
    return new Builder(cause);
  }

  /**
   * @return what it tells
   */
  public BannerKind kind() {
    return BannerKind.ADMIN_LOST;
  }

  /**
   * @return why the user is no longer a UI admin
   */
  public AdminLostCause cause() {
    return cause;
  }

  /**
   * @return the cluster the rights were read on
   */
  public long clusterId() {
    return clusterId;
  }

  /**
   * @return its name
   */
  public String clusterName() {
    return clusterName;
  }

  /**
   * @return the SPIFFE ID the rights were read as
   */
  public String principal() {
    return principal;
  }

  /**
   * @return when they were read: the read that found the rule gone, or the newest proof
   */
  public Instant checkedAt() {
    return checkedAt;
  }

  /**
   * @return false when the cluster refused the rules list (dropped only)
   */
  public boolean rightsKnown() {
    return rightsKnown;
  }

  /**
   * @return true when the user was admin there only through the server's bootstrap {@code
   *     admin_principal} (dropped only)
   */
  public boolean bootstrapOnly() {
    return bootstrapOnly;
  }

  /**
   * @return how long a proof counts, the setting {@code admin.proof-hours}
   */
  public long proofHours() {
    return proofHours;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof AdminLostBanner b
        && b.cause == cause
        && b.clusterId == clusterId
        && b.clusterName.equals(clusterName)
        && b.principal.equals(principal)
        && b.checkedAt.equals(checkedAt)
        && b.rightsKnown == rightsKnown
        && b.bootstrapOnly == bootstrapOnly
        && b.proofHours == proofHours;
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        cause,
        clusterId,
        clusterName,
        principal,
        checkedAt,
        rightsKnown,
        bootstrapOnly,
        proofHours);
  }

  @Override
  public String toString() {
    return "AdminLostBanner{" + cause.id() + ", " + clusterName + ", " + checkedAt + "}";
  }

  /** Builds an {@link AdminLostBanner}. */
  public static final class Builder {

    private final AdminLostCause cause;
    private long clusterId;
    private String clusterName;
    private String principal;
    private Instant checkedAt;
    private boolean rightsKnown = true;
    private boolean bootstrapOnly;
    private long proofHours;

    private Builder(AdminLostCause cause) {
      this.cause = cause;
    }

    /**
     * @param id the cluster
     * @param name its name
     * @return this builder
     */
    public Builder cluster(long id, String name) {
      this.clusterId = id;
      this.clusterName = name;
      return this;
    }

    /**
     * @param value the SPIFFE ID the rights were read as
     * @return this builder
     */
    public Builder principal(String value) {
      this.principal = value;
      return this;
    }

    /**
     * @param value when they were read
     * @return this builder
     */
    public Builder checkedAt(Instant value) {
      this.checkedAt = value;
      return this;
    }

    /**
     * @param value false when the cluster refused the rules list (true by default)
     * @return this builder
     */
    public Builder rightsKnown(boolean value) {
      this.rightsKnown = value;
      return this;
    }

    /**
     * @param value whether the user was admin only through the bootstrap {@code admin_principal}
     * @return this builder
     */
    public Builder bootstrapOnly(boolean value) {
      this.bootstrapOnly = value;
      return this;
    }

    /**
     * @param value how long a proof counts, in hours
     * @return this builder
     */
    public Builder proofHours(long value) {
      this.proofHours = value;
      return this;
    }

    /**
     * @return the banner
     */
    public AdminLostBanner build() {
      return new AdminLostBanner(this);
    }
  }
}
