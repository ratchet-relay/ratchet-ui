package com.ratchetrelay.ui.model.recovery;

import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.UserState;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * What a recovery session sees: the run, the UI admins, how people sign in, the users waiting or
 * disabled, and the run's recovery account once claimed.
 */
public final class RecoverySummary {

  private final RecoveryRun run;
  private final List<Admin> admins;
  private final List<LoginMethod> loginMethods;
  private final Registration registration;
  private final int pendingCount;
  private final List<AppUser> pending;
  private final int disabledCount;
  private final List<AppUser> disabled;
  private final Boolean clearAdminsDefault;
  private final AppUser claimed;
  private final boolean claimedIsAdmin;

  private RecoverySummary(Builder b) {
    this.run = b.run;
    this.admins = List.copyOf(b.admins);
    this.loginMethods = List.copyOf(b.loginMethods);
    this.registration = b.registration;
    this.pendingCount = b.pendingCount;
    this.pending = List.copyOf(b.pending);
    this.disabledCount = b.disabledCount;
    this.disabled = List.copyOf(b.disabled);
    this.clearAdminsDefault = b.clearAdminsDefault;
    this.claimed = b.claimed;
    this.claimedIsAdmin = b.claimedIsAdmin;
  }

  /**
   * @param run the running recovery
   * @param registration the registration settings in effect
   * @return a builder
   */
  public static Builder builder(RecoveryRun run, Registration registration) {
    return new Builder(run, registration);
  }

  /**
   * @return the running recovery
   */
  public RecoveryRun run() {
    return run;
  }

  /**
   * @return the users holding a certificate with {@code admin} on {@code *}, in id order
   */
  public List<Admin> admins() {
    return admins;
  }

  /**
   * @return every login method, presets included
   */
  public List<LoginMethod> loginMethods() {
    return loginMethods;
  }

  /**
   * @return the registration settings in effect
   */
  public Registration registration() {
    return registration;
  }

  /**
   * @return how many users wait for approval
   */
  public int pendingCount() {
    return pendingCount;
  }

  /**
   * @return the users waiting for approval, oldest first, at most a page
   */
  public List<AppUser> pending() {
    return pending;
  }

  /**
   * @return how many users are disabled
   */
  public int disabledCount() {
    return disabledCount;
  }

  /**
   * @return the disabled users, in id order, at most a page
   */
  public List<AppUser> disabled() {
    return disabled;
  }

  /**
   * @return whether finishing clears the other UI admins by default, empty when not set
   */
  public Optional<Boolean> clearAdminsDefault() {
    return Optional.ofNullable(clearAdminsDefault);
  }

  /**
   * @return the run's recovery account, empty before a sign-in claimed it
   */
  public Optional<AppUser> claimed() {
    return Optional.ofNullable(claimed);
  }

  /**
   * @return whether the recovery account holds a current proof of admin on {@code *} (then
   *     finishing may clear the other UI admins)
   */
  public boolean claimedIsAdmin() {
    return claimedIsAdmin;
  }

  /** A user holding a certificate with {@code admin} on {@code *} on at least one cluster. */
  public static final class Admin {

    private final long userId;
    private final String displayName;
    private final UserState state;
    private final List<AdminCluster> clusters;

    /**
     * @param userId the user
     * @param displayName its name
     * @param state its state
     * @param clusters the clusters where its certificate holds the right
     */
    public Admin(long userId, String displayName, UserState state, List<AdminCluster> clusters) {
      this.userId = userId;
      this.displayName = displayName;
      this.state = state;
      this.clusters = List.copyOf(clusters);
    }

    /**
     * @return the user
     */
    public long userId() {
      return userId;
    }

    /**
     * @return its name
     */
    public String displayName() {
      return displayName;
    }

    /**
     * @return its state
     */
    public UserState state() {
      return state;
    }

    /**
     * @return the clusters where its certificate holds the right, in id order
     */
    public List<AdminCluster> clusters() {
      return clusters;
    }
  }

  /** A cluster where an admin's certificate holds {@code admin} on {@code *}. */
  public static final class AdminCluster {

    private final long clusterId;
    private final String clusterName;
    private final Instant provedAt;

    /**
     * @param clusterId the cluster
     * @param clusterName its name
     * @param provedAt when the right was last proved, null when never
     */
    public AdminCluster(long clusterId, String clusterName, Instant provedAt) {
      this.clusterId = clusterId;
      this.clusterName = clusterName;
      this.provedAt = provedAt;
    }

    /**
     * @return the cluster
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
     * @return when the right was last proved, empty when never
     */
    public Optional<Instant> provedAt() {
      return Optional.ofNullable(provedAt);
    }
  }

  /** Builds a {@link RecoverySummary}. */
  public static final class Builder {

    private final RecoveryRun run;
    private final Registration registration;
    private List<Admin> admins = List.of();
    private List<LoginMethod> loginMethods = List.of();
    private int pendingCount;
    private List<AppUser> pending = List.of();
    private int disabledCount;
    private List<AppUser> disabled = List.of();
    private Boolean clearAdminsDefault;
    private AppUser claimed;
    private boolean claimedIsAdmin;

    private Builder(RecoveryRun run, Registration registration) {
      this.run = run;
      this.registration = registration;
    }

    /**
     * @param value the UI admins
     * @return this builder
     */
    public Builder admins(List<Admin> value) {
      this.admins = value;
      return this;
    }

    /**
     * @param value the login methods
     * @return this builder
     */
    public Builder loginMethods(List<LoginMethod> value) {
      this.loginMethods = value;
      return this;
    }

    /**
     * @param count how many users wait for approval
     * @param page the first of them
     * @return this builder
     */
    public Builder pending(int count, List<AppUser> page) {
      this.pendingCount = count;
      this.pending = page;
      return this;
    }

    /**
     * @param count how many users are disabled
     * @param page the first of them
     * @return this builder
     */
    public Builder disabled(int count, List<AppUser> page) {
      this.disabledCount = count;
      this.disabled = page;
      return this;
    }

    /**
     * @param value whether finishing clears the other UI admins by default, null when not set
     * @return this builder
     */
    public Builder clearAdminsDefault(Boolean value) {
      this.clearAdminsDefault = value;
      return this;
    }

    /**
     * @param user the recovery account, null when not claimed
     * @param admin whether it holds a current proof of admin on {@code *}
     * @return this builder
     */
    public Builder claimed(AppUser user, boolean admin) {
      this.claimed = user;
      this.claimedIsAdmin = user != null && admin;
      return this;
    }

    /**
     * @return the summary
     */
    public RecoverySummary build() {
      return new RecoverySummary(this);
    }
  }
}
