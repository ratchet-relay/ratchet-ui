package com.ratchetrelay.ui.model.banner;

import java.time.Instant;
import java.util.Objects;

/**
 * The rights read that took away a user's UI admin ({@code admin_lost}): it found the user's last
 * valid proof of admin on {@code *} gone. Kept until the user is a UI admin again or dismisses the
 * banner.
 */
public final class AdminLoss {

  private final long userId;
  private final long clusterId;
  private final String principal;
  private final Instant checkedAt;
  private final boolean rightsKnown;
  private final boolean bootstrapOnly;

  private AdminLoss(Builder b) {
    this.userId = b.userId;
    this.clusterId = b.clusterId;
    this.principal = Objects.requireNonNull(b.principal, "principal");
    this.checkedAt = Objects.requireNonNull(b.checkedAt, "checkedAt");
    this.rightsKnown = b.rightsKnown;
    this.bootstrapOnly = b.bootstrapOnly;
  }

  /**
   * @param userId the user
   * @param clusterId the cluster the read was made on
   * @return a builder
   */
  public static Builder builder(long userId, long clusterId) {
    return new Builder(userId, clusterId);
  }

  /**
   * @return the user
   */
  public long userId() {
    return userId;
  }

  /**
   * @return the cluster the read was made on
   */
  public long clusterId() {
    return clusterId;
  }

  /**
   * @return the SPIFFE ID the read was made as
   */
  public String principal() {
    return principal;
  }

  /**
   * @return when the read was made
   */
  public Instant checkedAt() {
    return checkedAt;
  }

  /**
   * @return false when the cluster refused the rules list
   */
  public boolean rightsKnown() {
    return rightsKnown;
  }

  /**
   * @return true when the user was admin there only through the server's bootstrap {@code
   *     admin_principal}
   */
  public boolean bootstrapOnly() {
    return bootstrapOnly;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof AdminLoss a
        && a.userId == userId
        && a.clusterId == clusterId
        && a.principal.equals(principal)
        && a.checkedAt.equals(checkedAt)
        && a.rightsKnown == rightsKnown
        && a.bootstrapOnly == bootstrapOnly;
  }

  @Override
  public int hashCode() {
    return Objects.hash(userId, clusterId, principal, checkedAt, rightsKnown, bootstrapOnly);
  }

  @Override
  public String toString() {
    return "AdminLoss{user " + userId + ", cluster " + clusterId + ", " + checkedAt + "}";
  }

  /** Builds an {@link AdminLoss}. */
  public static final class Builder {

    private final long userId;
    private final long clusterId;
    private String principal;
    private Instant checkedAt;
    private boolean rightsKnown = true;
    private boolean bootstrapOnly;

    private Builder(long userId, long clusterId) {
      this.userId = userId;
      this.clusterId = clusterId;
    }

    /**
     * @param value the SPIFFE ID the read was made as
     * @return this builder
     */
    public Builder principal(String value) {
      this.principal = value;
      return this;
    }

    /**
     * @param value when the read was made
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
     * @return the loss
     */
    public AdminLoss build() {
      return new AdminLoss(this);
    }
  }
}
